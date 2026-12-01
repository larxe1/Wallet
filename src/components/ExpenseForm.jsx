import React, { useState, useEffect, useId } from 'react';
import { format } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import { X, Calculator, Layers, ShieldCheck, Sparkles, AlertTriangle, Gauge } from 'lucide-react';
import { parseLocalDate } from '../utils/format';
import { getPrimaryWalletId } from '../utils/ledgerStart';
import {
  defaultExpenseClassForCategory,
  resolveExpenseClass,
  resolveRecurringExpenseClass,
} from '../utils/budgetMath';
import InlineCalculator from './InlineCalculator';
import './ExpenseForm.css';

const ExpenseForm = ({
  isOpen,
  onClose,
  onSave,
  expense,
  wallets = [],
  categories = [],
  paymentMethods = [],
  variableBills = [],
  defaultDate,
}) => {
  const uid = useId();
  const titleId = `expense-modal-title-${uid}`;
  const amountId = `expense-amount-${uid}`;
  const descId = `expense-desc-${uid}`;
  const categoryFieldId = `expense-category-${uid}`;
  const methodFieldId = `expense-method-${uid}`;
  const dateFieldId = `expense-date-${uid}`;
  const variableBillFieldId = `expense-varbill-${uid}`;
  const installmentSwitchId = `expense-installment-${uid}`;
  const installmentMonthsId = `expense-months-${uid}`;

  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [walletId, setWalletId] = useState('');
  const [walletError, setWalletError] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [paymentMethodId, setPaymentMethodId] = useState('');
  const [date, setDate] = useState(format(new Date(), 'yyyy-MM-dd'));
  const [expenseClass, setExpenseClass] = useState('non_essential');
  const [expenseClassTouched, setExpenseClassTouched] = useState(false);
  const [variableBillId, setVariableBillId] = useState('');
  const [isInstallment, setIsInstallment] = useState(false);
  const [installmentMonths, setInstallmentMonths] = useState(2);
  const [showCalc, setShowCalc] = useState(false);

  useEffect(() => {
    if (!isOpen) {
      setShowCalc(false);
      setWalletError('');
      return;
    }

    if (expense) {
      setAmount(
        expense.amount !== undefined && expense.amount !== null ? String(expense.amount) : '',
      );
      setDescription(expense.description || '');
      setWalletId(expense.wallet_id || '');
      const catId = expense.category_id || '';
      setCategoryId(catId);
      setPaymentMethodId(expense.payment_method_id || '');
      const rawDate = expense.expense_date || expense.date;
      setDate(
        rawDate ? format(parseLocalDate(rawDate), 'yyyy-MM-dd') : format(new Date(), 'yyyy-MM-dd'),
      );
      const cat = categories.find((c) => c.id === catId);
      setExpenseClass(resolveExpenseClass(expense.expense_class, cat?.name || expense.categories?.name));
      setExpenseClassTouched(true);
      setVariableBillId(expense.variable_bill_id || '');
      setIsInstallment(false);
      setInstallmentMonths(2);
    } else {
      const firstCat = categories.length > 0 ? categories[0] : null;
      setAmount('');
      setDescription('');
      setWalletId(getPrimaryWalletId(wallets) || '');
      setCategoryId(firstCat?.id || '');
      setPaymentMethodId(paymentMethods.length > 0 ? paymentMethods[0].id : '');
      setDate(
        defaultDate
          ? format(parseLocalDate(defaultDate), 'yyyy-MM-dd')
          : format(new Date(), 'yyyy-MM-dd'),
      );
      setExpenseClass(defaultExpenseClassForCategory(firstCat?.name));
      setExpenseClassTouched(false);
      setVariableBillId('');
      setIsInstallment(false);
      setInstallmentMonths(2);
    }
    setWalletError('');
    setShowCalc(false);
  }, [expense, wallets, categories, paymentMethods, defaultDate, isOpen]);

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

  const handleCategoryChange = (nextCatId) => {
    setCategoryId(nextCatId);
    if (!expense && !expenseClassTouched) {
      const cat = categories.find((c) => c.id === nextCatId);
      setExpenseClass(defaultExpenseClassForCategory(cat?.name));
    }
  };

  const handleVariableBillChange = (nextBillId) => {
    setVariableBillId(nextBillId);
    if (nextBillId && !expense && !expenseClassTouched) {
      const bill = variableBills.find((b) => b.id === nextBillId);
      if (bill) {
        setExpenseClass(resolveRecurringExpenseClass(bill));
      }
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    const numericAmount = Number(amount);
    if (!numericAmount || numericAmount <= 0) return;

    const resolvedWalletId = expense
      ? expense.wallet_id
      : walletId || getPrimaryWalletId(wallets);
    if (!resolvedWalletId) {
      setWalletError('No active wallet is available. Please refresh and try again.');
      return;
    }
    setWalletError('');

    onSave({
      amount: numericAmount,
      description,
      wallet_id: resolvedWalletId,
      category_id: categoryId,
      payment_method_id: paymentMethodId,
      expense_date: date,
      expense_class: expenseClass,
      variable_bill_id: variableBillId || null,
      is_installment: isInstallment,
      installment_months: isInstallment ? parseInt(installmentMonths, 10) || 2 : 1,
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
          className="ww-modal-backdrop"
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
            className="ww-modal-panel ww-expense-modal"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="ww-modal-header">
              <h2 id={titleId}>{expense ? 'Edit Expense' : 'Add Expense'}</h2>
              <button
                type="button"
                className="ww-modal-close"
                onClick={onClose}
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
                <div className="ww-amount-box ww-amount-expense">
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
                      className="ww-amount-input ww-amount-input-expense"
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
                <label htmlFor={descId}>Description</label>
                <input
                  id={descId}
                  type="text"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="What was this for?"
                />
              </div>

              <div className="ww-field">
                <label htmlFor={categoryFieldId}>Category</label>
                <select
                  id={categoryFieldId}
                  value={categoryId}
                  onChange={(e) => handleCategoryChange(e.target.value)}
                  required
                >
                  <option value="" disabled>
                    Select Category
                  </option>
                  {categories.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.icon} {c.name}
                    </option>
                  ))}
                </select>
              </div>

              {/* Essential vs Non-Essential Toggle */}
              <div className="ww-field">
                <label>Budget Classification</label>
                <div className="ww-class-toggle" role="group" aria-label="Expense classification">
                  <button
                    type="button"
                    className={`ww-class-btn ${expenseClass === 'essential' ? 'is-essential' : ''}`}
                    aria-pressed={expenseClass === 'essential'}
                    onClick={() => {
                      setExpenseClass('essential');
                      setExpenseClassTouched(true);
                    }}
                  >
                    <ShieldCheck size={14} aria-hidden="true" />
                    <span>Essential</span>
                  </button>
                  <button
                    type="button"
                    className={`ww-class-btn ${
                      expenseClass === 'non_essential' ? 'is-wants' : ''
                    }`}
                    aria-pressed={expenseClass === 'non_essential'}
                    onClick={() => {
                      setExpenseClass('non_essential');
                      setExpenseClassTouched(true);
                    }}
                  >
                    <Sparkles size={14} aria-hidden="true" />
                    <span>Non-Essential (Wants)</span>
                  </button>
                </div>
              </div>

              {variableBills.length > 0 && (
                <div className="ww-field">
                  <label htmlFor={variableBillFieldId}>
                    <Gauge size={13} className="ww-inline-icon" aria-hidden="true" /> Counts toward
                    Variable Bill (optional)
                  </label>
                  <select
                    id={variableBillFieldId}
                    value={variableBillId}
                    onChange={(e) => handleVariableBillChange(e.target.value)}
                  >
                    <option value="">None (regular expense)</option>
                    {variableBills.map((vb) => (
                      <option key={vb.id} value={vb.id}>
                        {vb.description || vb.categories?.name || 'Variable Bill'}
                      </option>
                    ))}
                  </select>
                </div>
              )}

              <div className="ww-form-row">
                <div className="ww-field">
                  <label htmlFor={methodFieldId}>Payment Method</label>
                  <select
                    id={methodFieldId}
                    value={paymentMethodId}
                    onChange={(e) => setPaymentMethodId(e.target.value)}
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

                <div className="ww-field">
                  <label htmlFor={dateFieldId}>Date</label>
                  <input
                    id={dateFieldId}
                    type="date"
                    value={date}
                    onChange={(e) => setDate(e.target.value)}
                    required
                  />
                </div>
              </div>

              {isArchivedDate && (
                <div className="ww-date-warning" role="status">
                  <AlertTriangle size={15} aria-hidden="true" />
                  <span>
                    Dates before December 1, 2026 are in the archived period and won&apos;t show in
                    current month views.
                  </span>
                </div>
              )}

              {!expense && (
                <div className="ww-installment-card">
                  <div className="ww-installment-header">
                    <div className="ww-installment-label-wrap">
                      <Layers
                        size={15}
                        strokeWidth={2.2}
                        className="ww-installment-icon"
                        aria-hidden="true"
                      />
                      <label htmlFor={installmentSwitchId} className="ww-installment-label">
                        Installment plan
                      </label>
                    </div>

                    <button
                      id={installmentSwitchId}
                      type="button"
                      role="switch"
                      aria-checked={isInstallment}
                      className={`ww-switch ${isInstallment ? 'active' : ''}`}
                      onClick={() => setIsInstallment((prev) => !prev)}
                    >
                      <motion.span
                        className="ww-switch-thumb"
                        layout
                        transition={{ type: 'spring', stiffness: 520, damping: 34 }}
                      />
                    </button>
                  </div>

                  <AnimatePresence initial={false}>
                    {isInstallment && (
                      <motion.div
                        className="ww-installment-months"
                        initial={{ opacity: 0, height: 0 }}
                        animate={{ opacity: 1, height: 'auto' }}
                        exit={{ opacity: 0, height: 0 }}
                        transition={{ duration: 0.18 }}
                      >
                        <div className="ww-field ww-installment-months-field">
                          <label htmlFor={installmentMonthsId}>Number of Months (2–60)</label>
                          <input
                            id={installmentMonthsId}
                            type="number"
                            min="2"
                            max="60"
                            value={installmentMonths}
                            onChange={(e) => setInstallmentMonths(e.target.value)}
                            required
                          />
                        </div>
                      </motion.div>
                    )}
                  </AnimatePresence>
                </div>
              )}

              {walletError && (
                <p className="ww-form-error" role="alert">
                  {walletError}
                </p>
              )}

              <div className="ww-modal-actions">
                <button type="button" onClick={onClose} className="ww-btn-cancel">
                  Cancel
                </button>
                <button type="submit" className="ww-btn-save">
                  {expense ? 'Save Changes' : 'Save Expense'}
                </button>
              </div>
            </form>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default ExpenseForm;
