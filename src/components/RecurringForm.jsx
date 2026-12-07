import React, { useState, useEffect, useId, useMemo } from 'react';
import { format } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  ArrowDownRight,
  ArrowUpRight,
  Calendar,
  Repeat,
  ShieldCheck,
  Sparkles,
  Gauge,
} from 'lucide-react';
import { formatDate, parseLocalDate } from '../utils/format';
import { getPrimaryWalletId } from '../utils/ledgerStart';
import {
  daysInMonth,
  defaultExpenseClassForCategory,
  formatYmd,
  parseYmd,
  resolveRecurringExpenseClass,
  todayLocalYmd,
} from '../utils/budgetMath';
import './RecurringForm.css';

const FREQUENCIES = [
  { id: 'monthly', label: 'Monthly' },
  { id: 'flexible_monthly', label: 'Flexible Monthly' },
  { id: 'interval', label: 'Every X Days' },
  { id: 'semi_annual', label: 'Semi-Annual' },
  { id: 'annual', label: 'Annual' },
];

const getOrdinal = (day) => {
  const num = Number(day) || 1;
  const mod100 = num % 100;
  if (mod100 >= 11 && mod100 <= 13) return `${num}th`;
  switch (num % 10) {
    case 1:
      return `${num}st`;
    case 2:
      return `${num}nd`;
    case 3:
      return `${num}rd`;
    default:
      return `${num}th`;
  }
};

const RecurringForm = ({
  isOpen,
  onClose,
  onSave,
  recurring,
  wallets = [],
  categories = [],
  paymentMethods = [],
}) => {
  const uid = useId();
  const titleId = `rec-modal-title-${uid}`;
  const amountId = `rec-amount-${uid}`;
  const descId = `rec-desc-${uid}`;
  const methodFieldId = `rec-method-${uid}`;
  const categoryFieldId = `rec-category-${uid}`;
  const statusSwitchId = `rec-status-${uid}`;
  const anchorDateId = `rec-anchor-date-${uid}`;
  const endDateId = `rec-end-date-${uid}`;
  const eomCheckboxId = `rec-eom-${uid}`;
  const intervalDaysId = `rec-interval-${uid}`;
  const variableSwitchId = `rec-variable-${uid}`;
  const spilloverRangeId = `rec-spillover-${uid}`;

  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [walletId, setWalletId] = useState('');
  const [walletError, setWalletError] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [paymentMethodId, setPaymentMethodId] = useState('');
  const [isActive, setIsActive] = useState(true);
  const [type, setType] = useState('expense');
  const [frequencyType, setFrequencyType] = useState('monthly');
  const [startDate, setStartDate] = useState(todayLocalYmd());
  const [endDate, setEndDate] = useState('');
  const [endOfMonth, setEndOfMonth] = useState(false);
  const [intervalDays, setIntervalDays] = useState(30);
  const [expenseClass, setExpenseClass] = useState('essential');
  const [expenseClassTouched, setExpenseClassTouched] = useState(false);
  const [isVariableBill, setIsVariableBill] = useState(false);
  const [spilloverWantsPct, setSpilloverWantsPct] = useState(50);

  useEffect(() => {
    if (!isOpen) {
      setWalletError('');
      return;
    }

    if (recurring) {
      setAmount(
        recurring.amount !== undefined && recurring.amount !== null
          ? String(recurring.amount)
          : '',
      );
      setDescription(recurring.description || '');
      setWalletId(recurring.wallet_id || '');
      const catId = recurring.category_id || (categories.length > 0 ? categories[0].id : '');
      setCategoryId(catId);
      setPaymentMethodId(
        recurring.payment_method_id || (paymentMethods.length > 0 ? paymentMethods[0].id : ''),
      );
      setIsActive(recurring.is_active !== false);
      setType(recurring.type || 'expense');
      setFrequencyType(recurring.frequency_type || 'monthly');

      if (recurring.start_date) {
        setStartDate(format(parseLocalDate(recurring.start_date), 'yyyy-MM-dd'));
      } else {
        const now = new Date();
        const dom = Math.max(1, Number(recurring.day_of_month) || now.getDate());
        const clamped = Math.min(dom, daysInMonth(now.getFullYear(), now.getMonth() + 1));
        setStartDate(formatYmd(now.getFullYear(), now.getMonth() + 1, clamped));
      }

      setEndDate(recurring.end_date ? format(parseLocalDate(recurring.end_date), 'yyyy-MM-dd') : '');
      setEndOfMonth(Boolean(recurring.end_of_month));
      setIntervalDays(recurring.interval_days || 30);
      setExpenseClass(resolveRecurringExpenseClass(recurring));
      setExpenseClassTouched(true);
      setIsVariableBill(Boolean(recurring.is_variable_bill));
      setSpilloverWantsPct(
        recurring.spillover_wants_pct != null ? Number(recurring.spillover_wants_pct) : 50,
      );
    } else {
      const initialCat = categories.length > 0 ? categories[0] : null;
      setAmount('');
      setDescription('');
      setWalletId(getPrimaryWalletId(wallets) || '');
      setCategoryId(initialCat?.id || '');
      setPaymentMethodId(paymentMethods.length > 0 ? paymentMethods[0].id : '');
      setIsActive(true);
      setType('expense');
      setFrequencyType('monthly');
      setStartDate(todayLocalYmd());
      setEndDate('');
      setEndOfMonth(false);
      setIntervalDays(30);
      setExpenseClass(defaultExpenseClassForCategory(initialCat?.name));
      setExpenseClassTouched(false);
      setIsVariableBill(false);
      setSpilloverWantsPct(50);
    }
    setWalletError('');
  }, [recurring, wallets, categories, paymentMethods, isOpen]);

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
    if (!recurring && !expenseClassTouched) {
      const cat = categories.find((c) => c.id === nextCatId);
      setExpenseClass(defaultExpenseClassForCategory(cat?.name));
    }
  };

  const schedulePreview = useMemo(() => {
    let basePreview;
    if (frequencyType === 'flexible_monthly') {
      basePreview =
        'No fixed calendar date. Appears in your Monthly & Calendar checklists for 1-tap logging.';
    } else {
      const parsed = parseYmd(startDate);
      const dayNum = parsed?.day || 1;
      if (frequencyType === 'interval') {
        const step = Math.max(1, Number(intervalDays) || 1);
        basePreview = startDate
          ? `Repeats every ${step} ${step === 1 ? 'day' : 'days'} starting ${formatDate(startDate, 'MMM d, yyyy')}.`
          : `Repeats every ${step} days.`;
      } else if (frequencyType === 'semi_annual') {
        basePreview = endOfMonth
          ? `Repeats every 6 months on the last day of the month (anchored to ${startDate ? formatDate(startDate, 'MMM yyyy') : 'selected month'}).`
          : `Repeats every 6 months on the ${getOrdinal(dayNum)} (anchored to ${startDate ? formatDate(startDate, 'MMM d, yyyy') : 'anchor date'}).`;
      } else if (frequencyType === 'annual') {
        basePreview = endOfMonth
          ? `Repeats once a year on the last day of ${startDate ? formatDate(startDate, 'MMMM') : 'the anchor month'}.`
          : `Repeats once a year on ${startDate ? formatDate(startDate, 'MMMM d') : 'the anchor date'}.`;
      } else {
        let base;
        if (endOfMonth) {
          base =
            'Posts on the last day of every month (28th/29th in Feb, 30th in Apr/Jun/Sep/Nov).';
        } else if (dayNum >= 29) {
          base = `Posts on the ${getOrdinal(dayNum)} — automatically adjusts to month length in shorter months.`;
        } else {
          base = `Posts on the ${getOrdinal(dayNum)} of every month.`;
        }
        if (parsed && formatYmd(parsed.year, parsed.month, parsed.day) > todayLocalYmd()) {
          basePreview = `${base.replace(/\.$/, '')} starting ${formatDate(startDate, 'MMM d, yyyy')}.`;
        } else {
          basePreview = base;
        }
      }
    }

    if (endDate) {
      return `${basePreview.replace(/\.$/, '')} until ${formatDate(endDate, 'MMM d, yyyy')}.`;
    }
    return basePreview;
  }, [frequencyType, startDate, endDate, endOfMonth, intervalDays]);

  const handleSubmit = (e) => {
    e.preventDefault();
    const numericAmount = Number(amount);
    if (!numericAmount || numericAmount <= 0) return;

    const resolvedWalletId = recurring
      ? recurring.wallet_id
      : walletId || getPrimaryWalletId(wallets);
    if (!resolvedWalletId) {
      setWalletError('No active wallet is available. Please refresh and try again.');
      return;
    }
    const effectiveStartDate =
      frequencyType === 'flexible_monthly' ? null : startDate || todayLocalYmd();
    if (endDate && effectiveStartDate && endDate < effectiveStartDate) {
      setWalletError('End date must be on or after the start date.');
      return;
    }
    setWalletError('');

    const parsedAnchor = parseYmd(startDate);
    const anchorDay = parsedAnchor?.day || 1;
    const isFixedCal =
      frequencyType === 'monthly' ||
      frequencyType === 'semi_annual' ||
      frequencyType === 'annual';

    onSave({
      type,
      amount: numericAmount,
      description,
      wallet_id: resolvedWalletId,
      category_id: type === 'income' ? null : categoryId,
      payment_method_id: type === 'income' ? null : paymentMethodId,
      frequency_type: frequencyType,
      day_of_month: isFixedCal ? anchorDay : null,
      start_date: effectiveStartDate,
      end_date: endDate || null,
      interval_days: frequencyType === 'interval' ? Math.max(1, parseInt(intervalDays, 10) || 1) : null,
      end_of_month: isFixedCal ? Boolean(endOfMonth) : false,
      expense_class: type === 'income' ? 'essential' : expenseClass,
      is_variable_bill: type === 'income' ? false : Boolean(isVariableBill),
      spillover_wants_pct:
        type === 'income' || !isVariableBill
          ? 50
          : Math.min(100, Math.max(0, Number(spilloverWantsPct) || 0)),
      is_active: isActive,
    });
  };

  const handleOverlayClick = (e) => {
    if (e.target === e.currentTarget) {
      onClose();
    }
  };

  const wantsSplit = Math.min(100, Math.max(0, Number(spilloverWantsPct) || 0));
  const emergencySplit = 100 - wantsSplit;

  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          className="ww-rec-backdrop"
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
            className="ww-rec-panel"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="ww-rec-header">
              <h2 id={titleId}>
                {recurring ? 'Edit Recurring Transaction' : 'Add Recurring Transaction'}
              </h2>
              <button
                type="button"
                className="ww-rec-close"
                onClick={onClose}
                aria-label="Close modal"
              >
                <X size={18} strokeWidth={2.2} aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={handleSubmit} className="ww-rec-form">
              <div className="ww-segmented" role="group" aria-label="Transaction type">
                {['expense', 'income'].map((itemType) => {
                  const selected = type === itemType;
                  return (
                    <button
                      key={itemType}
                      type="button"
                      className={`ww-segmented-btn ${selected ? `selected-${itemType}` : ''}`}
                      aria-pressed={selected}
                      onClick={() => setType(itemType)}
                    >
                      {selected && (
                        <motion.span
                          layoutId={`rec-type-pill-${uid}`}
                          className={`ww-segmented-bg ${itemType}`}
                          transition={{ type: 'spring', stiffness: 440, damping: 34 }}
                        />
                      )}
                      <span className="ww-segmented-label">
                        {itemType === 'expense' ? (
                          <ArrowUpRight size={15} strokeWidth={2.2} aria-hidden="true" />
                        ) : (
                          <ArrowDownRight size={15} strokeWidth={2.2} aria-hidden="true" />
                        )}
                        <span>{itemType === 'expense' ? 'Expense' : 'Income'}</span>
                      </span>
                    </button>
                  );
                })}
              </div>

              <div className="ww-rec-field">
                <label htmlFor={amountId} className="ww-rec-sr-only">
                  {isVariableBill && type === 'expense' ? 'Monthly Cap (PHP)' : 'Amount (PHP)'}
                </label>
                <div className={`ww-rec-amount-box ${type === 'income' ? 'income' : 'expense'}`}>
                  <span className="ww-rec-currency" aria-hidden="true">
                    ₱
                  </span>
                  <input
                    id={amountId}
                    type="number"
                    step="0.01"
                    min="0.01"
                    value={amount}
                    onChange={(e) => setAmount(e.target.value)}
                    placeholder="0.00"
                    required
                    className={`ww-rec-amount-input ${type === 'income' ? 'income' : 'expense'}`}
                    autoFocus
                  />
                </div>
              </div>

              <div className="ww-rec-field">
                <label htmlFor={descId}>Description</label>
                <input
                  id={descId}
                  type="text"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="e.g. Monthly Rent, Electricity, Car Insurance"
                  required
                />
              </div>

              {type === 'expense' && (
                <>
                  <div className="ww-rec-row">
                    <div className="ww-rec-field">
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

                    <div className="ww-rec-field">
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
                            {c.name}
                          </option>
                        ))}
                      </select>
                    </div>
                  </div>

                  {/* Essential vs Non-Essential Toggle */}
                  <div className="ww-rec-field">
                    <label>Budget Classification</label>
                    <div className="ww-segmented" role="group" aria-label="Budget classification">
                      {[
                        { id: 'essential', label: 'Essential', Icon: ShieldCheck },
                        { id: 'non_essential', label: 'Non-Essential (Wants)', Icon: Sparkles },
                      ].map(({ id, label, Icon }) => {
                        const selected = expenseClass === id;
                        return (
                          <button
                            key={id}
                            type="button"
                            className={`ww-segmented-btn ${selected ? 'selected-freq' : ''}`}
                            aria-pressed={selected}
                            onClick={() => {
                              setExpenseClass(id);
                              setExpenseClassTouched(true);
                            }}
                          >
                            {selected && (
                              <motion.span
                                layoutId={`rec-class-pill-${uid}`}
                                className="ww-segmented-bg freq"
                                transition={{ type: 'spring', stiffness: 440, damping: 34 }}
                              />
                            )}
                            <span className="ww-segmented-label">
                              <Icon size={14} strokeWidth={2.2} aria-hidden="true" />
                              <span>{label}</span>
                            </span>
                          </button>
                        );
                      })}
                    </div>
                  </div>
                </>
              )}

              <div className="ww-rec-field">
                <label htmlFor={statusSwitchId}>Status</label>
                <div className="ww-rec-status-box">
                  <button
                    id={statusSwitchId}
                    type="button"
                    role="switch"
                    aria-checked={isActive}
                    className={`ww-rec-switch ${isActive ? 'active' : ''}`}
                    onClick={() => setIsActive((prev) => !prev)}
                  >
                    <motion.span
                      className="ww-rec-switch-thumb"
                      layout
                      transition={{ type: 'spring', stiffness: 520, damping: 34 }}
                    />
                  </button>
                  <span className={`ww-rec-status-text ${isActive ? 'active' : ''}`}>
                    {isActive ? 'Active' : 'Paused'}
                  </span>
                </div>
              </div>

              <div className="ww-rec-field">
                <label>Schedule Frequency</label>
                <div className="ww-freq-grid" role="group" aria-label="Schedule frequency">
                  {FREQUENCIES.map(({ id, label }) => {
                    const selected = frequencyType === id;
                    return (
                      <button
                        key={id}
                        type="button"
                        className={`ww-freq-chip ${selected ? 'is-selected' : ''}`}
                        aria-pressed={selected}
                        onClick={() => {
                          setFrequencyType(id);
                          if (!startDate) {
                            setStartDate(todayLocalYmd());
                          }
                        }}
                      >
                        {label}
                      </button>
                    );
                  })}
                </div>
              </div>

              {frequencyType !== 'flexible_monthly' && (
                <div className="ww-rec-schedule-panel">
                  <div className="ww-rec-row">
                    <div className="ww-rec-field">
                      <label htmlFor={anchorDateId}>
                        <Calendar size={13} className="ww-inline-icon" aria-hidden="true" />{' '}
                        {frequencyType === 'interval' || frequencyType === 'monthly'
                          ? 'Start Date'
                          : 'Anchor Date'}
                      </label>
                      <input
                        id={anchorDateId}
                        type="date"
                        value={startDate}
                        onChange={(e) => setStartDate(e.target.value)}
                        required
                      />
                    </div>

                    {frequencyType === 'interval' ? (
                      <div className="ww-rec-field">
                        <label htmlFor={intervalDaysId}>
                          <Repeat size={13} className="ww-inline-icon" aria-hidden="true" /> Every X
                          Days
                        </label>
                        <input
                          id={intervalDaysId}
                          type="number"
                          min="1"
                          value={intervalDays}
                          onChange={(e) => setIntervalDays(e.target.value)}
                          required
                        />
                      </div>
                    ) : (
                      <div className="ww-rec-field">
                        <label htmlFor={eomCheckboxId}>End of Month</label>
                        <label htmlFor={eomCheckboxId} className="ww-rec-checkbox-box">
                          <input
                            id={eomCheckboxId}
                            type="checkbox"
                            checked={endOfMonth}
                            onChange={(e) => setEndOfMonth(e.target.checked)}
                          />
                          <span>Always post on last day of month</span>
                        </label>
                      </div>
                    )}
                  </div>

                  <div className="ww-rec-field">
                    <label htmlFor={endDateId}>
                      <Calendar size={13} className="ww-inline-icon" aria-hidden="true" /> End Date
                      (optional)
                    </label>
                    <input
                      id={endDateId}
                      type="date"
                      min={startDate || undefined}
                      value={endDate}
                      onChange={(e) => setEndDate(e.target.value)}
                    />
                  </div>
                </div>
              )}

              {frequencyType === 'flexible_monthly' && (
                <div className="ww-rec-field">
                  <label htmlFor={endDateId}>
                    <Calendar size={13} className="ww-inline-icon" aria-hidden="true" /> End Date
                    (optional)
                  </label>
                  <input
                    id={endDateId}
                    type="date"
                    value={endDate}
                    onChange={(e) => setEndDate(e.target.value)}
                  />
                </div>
              )}

              <p className="ww-rec-preview">{schedulePreview}</p>

              {/* Variable / Capped Bill Option */}
              {type === 'expense' && (
                <div className="ww-rec-variable-card">
                  <div className="ww-rec-variable-head">
                    <div className="ww-rec-variable-title">
                      <Gauge size={15} aria-hidden="true" />
                      <div>
                        <label htmlFor={variableSwitchId}>Variable / Capped Bill</label>
                        <p className="ww-rec-variable-sub">
                          Reserve a monthly cap; mark settled when billed to split any leftover
                        </p>
                      </div>
                    </div>
                    <button
                      id={variableSwitchId}
                      type="button"
                      role="switch"
                      aria-checked={isVariableBill}
                      className={`ww-rec-switch ${isVariableBill ? 'active' : ''}`}
                      onClick={() => setIsVariableBill((prev) => !prev)}
                    >
                      <motion.span
                        className="ww-rec-switch-thumb"
                        layout
                        transition={{ type: 'spring', stiffness: 520, damping: 34 }}
                      />
                    </button>
                  </div>

                  {isVariableBill && (
                    <div className="ww-rec-spillover">
                      <div className="ww-rec-spillover-labels">
                        <label htmlFor={spilloverRangeId}>Leftover Split When Settled</label>
                        <span className="tabular-nums">
                          {wantsSplit}% Wants · {emergencySplit}% Emergency
                        </span>
                      </div>
                      <input
                        id={spilloverRangeId}
                        type="range"
                        min="0"
                        max="100"
                        step="5"
                        value={wantsSplit}
                        onChange={(e) => setSpilloverWantsPct(Number(e.target.value))}
                      />
                    </div>
                  )}
                </div>
              )}

              {walletError && (
                <p className="ww-rec-error" role="alert">
                  {walletError}
                </p>
              )}

              <div className="ww-rec-actions">
                <button type="button" onClick={onClose} className="ww-rec-cancel">
                  Cancel
                </button>
                <button type="submit" className="ww-rec-save">
                  {recurring ? 'Save Changes' : 'Save Recurring'}
                </button>
              </div>
            </form>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default RecurringForm;
