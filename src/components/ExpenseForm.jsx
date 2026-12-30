import React, { useState, useEffect, useId, useMemo, useRef } from 'react';
import { format, subDays } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  Calculator,
  Layers,
  ShieldCheck,
  Sparkles,
  AlertTriangle,
  Gauge,
  PiggyBank,
  Users,
  Plus,
  Trash2,
  Paperclip,
  BookmarkPlus,
  Zap,
  Image as ImageIcon,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import {
  deleteReceipt,
  getReceiptSignedUrl,
  MAX_RECEIPT_BYTES,
  uploadReceipt,
} from '../utils/receiptStorage';
import { formatCurrency, parseLocalDate } from '../utils/format';
import { getPrimaryWalletId } from '../utils/ledgerStart';
import {
  computeGroupSplitDebts,
  fromCents,
  inferSplitRefundAllocation,
  isGroceryCategory,
  isLinkedRecurringExpense,
  isUtilitiesBudgetExpense,
  resolveExpenseClass,
  resolveRecurringExpenseClass,
} from '../utils/budgetMath';
import { rankCategories } from '../utils/smartCategories';
import { createSubmitGuard } from '../utils/submitGuard';
import InlineCalculator from './InlineCalculator';
import CategoryIcon from './CategoryIcon';
import './ExpenseForm.css';

const LAST_PAYMENT_METHOD_KEY = 'mt_last_payment_method_id';
const GROUP_COUNT_CHIPS = [2, 3, 4, 5, 6];
const SPLIT_REFUND_OPTIONS = [
  { value: 'wants', label: 'Wants' },
  { value: 'grocery', label: 'Grocery' },
  { value: 'utilities', label: 'Utilities' },
  { value: 'emergency', label: 'Emergency' },
  { value: 'sinking', label: 'Sinking' },
];

function createSplitParticipant(seq) {
  return { id: `split-p-${Date.now()}-${seq}`, name: '', amount: '' };
}

function getDefaultPaymentMethodId(paymentMethods) {
  if (!Array.isArray(paymentMethods) || paymentMethods.length === 0) return '';
  try {
    const saved = localStorage.getItem(LAST_PAYMENT_METHOD_KEY);
    if (saved && paymentMethods.some((pm) => String(pm.id) === saved)) {
      const matched = paymentMethods.find((pm) => String(pm.id) === saved);
      if (matched) return matched.id;
    }
  } catch {
    // ignore storage errors
  }
  return paymentMethods[0].id;
}

const ExpenseForm = ({
  isOpen,
  onClose,
  onSave,
  expense,
  wallets = [],
  categories = [],
  paymentMethods = [],
  variableBills = [],
  sinkingFunds = [],
  defaultDate,
  utilitiesBudgetActive = false,
  keywordStats = [],
  usageMap = null,
  autoSortEnabled = true,
  templates = [],
  onCreateTemplate = null,
}) => {
  const { user } = useAuth();
  const uid = useId();
  const titleId = `expense-modal-title-${uid}`;
  const amountId = `expense-amount-${uid}`;
  const descId = `expense-desc-${uid}`;
  const categoryFieldId = `expense-category-${uid}`;
  const methodFieldId = `expense-method-${uid}`;
  const dateFieldId = `expense-date-${uid}`;
  const variableBillFieldId = `expense-varbill-${uid}`;
  const efSwitchId = `expense-ef-${uid}`;
  const sfSwitchId = `expense-sf-${uid}`;
  const sfSelectId = `expense-sf-select-${uid}`;
  const installmentSwitchId = `expense-installment-${uid}`;
  const installmentMonthsId = `expense-months-${uid}`;
  const splitSwitchId = `expense-split-${uid}`;
  const splitPeopleCountId = `expense-split-count-${uid}`;
  const splitGroupLabelId = `expense-split-label-${uid}`;
  const splitDueDateId = `expense-split-due-${uid}`;
  const splitRefundId = `expense-split-refund-${uid}`;

  const isEditing = Boolean(expense?.id);
  const amountInputRef = useRef(null);
  const participantSeqRef = useRef(1);
  const receiptInputRef = useRef(null);

  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [walletId, setWalletId] = useState('');
  const [walletError, setWalletError] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [categoryManuallyPicked, setCategoryManuallyPicked] = useState(false);
  const [paymentMethodId, setPaymentMethodId] = useState('');
  const [date, setDate] = useState(format(new Date(), 'yyyy-MM-dd'));
  const [expenseClass, setExpenseClass] = useState('non_essential');
  const [variableBillId, setVariableBillId] = useState('');
  const [variableBillManuallySet, setVariableBillManuallySet] = useState(false);
  const [useEmergencyFund, setUseEmergencyFund] = useState(false);
  const [useSinkingFund, setUseSinkingFund] = useState(false);
  const [sinkingFundId, setSinkingFundId] = useState('');
  const [isInstallment, setIsInstallment] = useState(false);
  const [installmentMonths, setInstallmentMonths] = useState(2);
  const [splitEnabled, setSplitEnabled] = useState(false);
  const [splitMode, setSplitMode] = useState('group');
  const [splitTotalPeople, setSplitTotalPeople] = useState(2);
  const [splitIncludeMe, setSplitIncludeMe] = useState(true);
  const [splitGroupName, setSplitGroupName] = useState('');
  const [splitEqual, setSplitEqual] = useState(true);
  const [splitParticipants, setSplitParticipants] = useState(() => [createSplitParticipant(0)]);
  const [splitDueDate, setSplitDueDate] = useState('');
  const [splitRefundAllocation, setSplitRefundAllocation] = useState('wants');
  const [splitRefundManual, setSplitRefundManual] = useState(false);
  const [splitError, setSplitError] = useState('');
  const [showCalc, setShowCalc] = useState(false);
  const [receiptPath, setReceiptPath] = useState(null);
  const [receiptUrl, setReceiptUrl] = useState('');
  const [receiptUploading, setReceiptUploading] = useState(false);
  const [receiptError, setReceiptError] = useState('');
  const [receiptLightboxOpen, setReceiptLightboxOpen] = useState(false);
  const [showSaveTemplate, setShowSaveTemplate] = useState(false);
  const [templateName, setTemplateName] = useState('');
  const [savingTemplate, setSavingTemplate] = useState(false);
  const [templateMsg, setTemplateMsg] = useState(null);
  const [submitGuard] = useState(() => createSubmitGuard());
  const submitSeqRef = useRef(0);
  const [submittingMode, setSubmittingMode] = useState(null);
  const isSubmitting = submittingMode !== null;

  const smartConfigRef = useRef({ usageMap, keywordStats, autoSortEnabled });
  smartConfigRef.current = { usageMap, keywordStats, autoSortEnabled };

  const categoryRanking = useMemo(
    () =>
      rankCategories({
        categories,
        description,
        usageMap,
        keywordStats,
        autoSortEnabled,
      }),
    [categories, description, usageMap, keywordStats, autoSortEnabled],
  );

  const orderedCategories =
    categoryRanking.orderedCategories.length > 0 ? categoryRanking.orderedCategories : categories;

  const quickPickCategories = useMemo(
    () => orderedCategories.slice(0, 6),
    [orderedCategories],
  );

  const isAutoSuggested = Boolean(
    !isEditing &&
      !categoryManuallyPicked &&
      categoryRanking.suggestedCategoryId &&
      categoryId === categoryRanking.suggestedCategoryId,
  );

  const activeSinkingFunds = useMemo(
    () => (sinkingFunds || []).filter((f) => f && f.is_active !== false),
    [sinkingFunds],
  );

  const selectableSinkingFunds = useMemo(() => {
    if (expense?.sinking_fund_id && !activeSinkingFunds.some((f) => f.id === expense.sinking_fund_id)) {
      const existing = (sinkingFunds || []).find((f) => f && f.id === expense.sinking_fund_id);
      if (existing) return [...activeSinkingFunds, existing];
    }
    return activeSinkingFunds;
  }, [activeSinkingFunds, sinkingFunds, expense]);

  const activeVariableBills = useMemo(
    () =>
      (variableBills || []).filter(
        (b) => b.is_active !== false && (!b.type || b.type === 'expense'),
      ),
    [variableBills],
  );

  const matchingCategoryBills = useMemo(
    () =>
      categoryId
        ? activeVariableBills.filter(
            (b) => (b.category_id ?? b.categoryId) === categoryId,
          )
        : [],
    [activeVariableBills, categoryId],
  );

  const selectedCategory = useMemo(
    () => categories.find((c) => c.id === categoryId) || null,
    [categories, categoryId],
  );

  const selectedBill = variableBillId
    ? activeVariableBills.find((b) => b.id === variableBillId) ||
      variableBills.find((b) => b.id === variableBillId) ||
      null
    : null;
  const isLinkedToRecurringRule = Boolean(expense?.is_recurring || expense?.recurring_id);
  const isLinkedRecurring =
    !useEmergencyFund && !useSinkingFund && (isLinkedToRecurringRule || Boolean(variableBillId));
  const effectiveExpenseClass = (() => {
    if (useEmergencyFund || useSinkingFund) return 'non_essential';
    if (variableBillId) {
      if (selectedBill) {
        return resolveRecurringExpenseClass(selectedBill);
      }
      if (expense && variableBillId === (expense.variable_bill_id || '')) {
        return expenseClass;
      }
      return 'non_essential';
    }
    if (isLinkedToRecurringRule) {
      return expenseClass;
    }
    return 'non_essential';
  })();

  const selectedSinkingFund = useMemo(
    () => selectableSinkingFunds.find((f) => f.id === sinkingFundId) || null,
    [selectableSinkingFunds, sinkingFundId],
  );

  const routingHint = (() => {
    if (useEmergencyFund) {
      return utilitiesBudgetActive
        ? "Deducts from your Emergency Fund (won't affect Wants, Grocery, or Utilities)"
        : "Deducts from your Emergency Fund (won't affect Wants or Grocery)";
    }
    if (useSinkingFund) {
      if (selectedSinkingFund) {
        return utilitiesBudgetActive
          ? `Deducts from Sinking Fund: ${selectedSinkingFund.name} (won't affect Wants, Grocery, or Utilities)`
          : `Deducts from Sinking Fund: ${selectedSinkingFund.name} (won't affect Wants or Grocery)`;
      }
      return 'Select a Sinking Fund to deduct from';
    }
    if (variableBillId) {
      const billName =
        selectedBill?.description || selectedBill?.categories?.name || 'Variable Bill';
      return `Counts toward Variable Bill: ${billName}`;
    }
    if (isGroceryCategory(selectedCategory?.name)) {
      return 'Counts toward your Grocery Budget';
    }
    if (
      utilitiesBudgetActive &&
      isUtilitiesBudgetExpense(
        {
          use_emergency_fund: useEmergencyFund,
          variable_bill_id: variableBillId,
          is_recurring: isLinkedToRecurringRule,
        },
        selectedCategory?.name,
      )
    ) {
      return 'Counts toward your Utilities / Bills Budget';
    }
    if (isLinkedToRecurringRule && effectiveExpenseClass === 'essential') {
      return 'Counts toward Essential Commitments (Recurring)';
    }
    return 'Counts toward Wants Allowance';
  })();

  const inferredRefundAllocation = useMemo(
    () =>
      inferSplitRefundAllocation({
        expenseClass: effectiveExpenseClass,
        categoryName: selectedCategory?.name,
        useEmergencyFund,
        useSinkingFund,
        isVariableBill: Boolean(variableBillId),
      }),
    [effectiveExpenseClass, selectedCategory?.name, useEmergencyFund, useSinkingFund, variableBillId],
  );

  useEffect(() => {
    if (!splitRefundManual) {
      setSplitRefundAllocation(inferredRefundAllocation);
    }
  }, [inferredRefundAllocation, splitRefundManual]);

  const splitResult = useMemo(() => {
    if (!splitEnabled || isEditing) return null;
    return computeGroupSplitDebts({
      totalAmount: Number(amount),
      mode: splitMode,
      totalPeople: parseInt(splitTotalPeople, 10) || 2,
      includeMe: splitIncludeMe,
      groupName: splitGroupName,
      participants: splitParticipants,
      equalSplit: splitEqual,
      description,
      expenseDate: date,
      dueDate: splitDueDate || null,
      refundAllocation: splitRefundAllocation,
    });
  }, [
    splitEnabled,
    isEditing,
    amount,
    splitMode,
    splitTotalPeople,
    splitIncludeMe,
    splitGroupName,
    splitParticipants,
    splitEqual,
    description,
    date,
    splitDueDate,
    splitRefundAllocation,
  ]);

  useEffect(() => {
    if (!isOpen) {
      setShowCalc(false);
      setWalletError('');
      setSplitError('');
      submitSeqRef.current += 1;
      submitGuard.release();
      setSubmittingMode(null);
      return;
    }

    if (expense) {
      setAmount(
        expense.amount !== undefined && expense.amount !== null ? String(expense.amount) : '',
      );
      setDescription(expense.description || '');
      setWalletId(expense.wallet_id || getPrimaryWalletId(wallets) || '');
      const catId = expense.category_id || '';
      setCategoryId(catId);
      setPaymentMethodId(
        expense.payment_method_id || getDefaultPaymentMethodId(paymentMethods),
      );
      const rawDate = expense.expense_date || expense.date;
      setDate(
        rawDate
          ? format(parseLocalDate(rawDate), 'yyyy-MM-dd')
          : defaultDate
            ? format(parseLocalDate(defaultDate), 'yyyy-MM-dd')
            : format(new Date(), 'yyyy-MM-dd'),
      );
      const cat = categories.find((c) => c.id === catId);
      const linked = isLinkedRecurringExpense(expense);
      setExpenseClass(
        linked
          ? resolveExpenseClass(expense.expense_class, cat?.name || expense.categories?.name)
          : 'non_essential',
      );
      const efFlag = Boolean(expense.use_emergency_fund);
      const sfId = !efFlag && expense.sinking_fund_id ? String(expense.sinking_fund_id) : '';
      setUseEmergencyFund(efFlag);
      setUseSinkingFund(Boolean(sfId));
      setSinkingFundId(sfId || activeSinkingFunds[0]?.id || '');
      const existingBillId = efFlag || sfId ? '' : expense.variable_bill_id || '';
      setVariableBillId(existingBillId);
      setVariableBillManuallySet(Boolean(existingBillId));
      setCategoryManuallyPicked(Boolean(catId));
      setIsInstallment(false);
      setInstallmentMonths(2);
      const existingReceipt = expense.receipt_path || null;
      setReceiptPath(existingReceipt);
      setReceiptUrl('');
      if (existingReceipt) {
        getReceiptSignedUrl(existingReceipt).then((res) => {
          if (!res?.error && res?.url) setReceiptUrl(res.url);
        });
      }
    } else {
      const initialRanked = rankCategories({
        categories,
        description: '',
        usageMap: smartConfigRef.current.usageMap,
        keywordStats: smartConfigRef.current.keywordStats,
        autoSortEnabled: smartConfigRef.current.autoSortEnabled,
      });
      const firstCat =
        initialRanked.orderedCategories[0] || (categories.length > 0 ? categories[0] : null);
      const initialCatId = firstCat?.id || '';
      const initialMatches = initialCatId
        ? activeVariableBills.filter(
            (b) => (b.category_id ?? b.categoryId) === initialCatId,
          )
        : [];
      setAmount('');
      setDescription('');
      setWalletId(getPrimaryWalletId(wallets) || '');
      setCategoryId(initialCatId);
      setCategoryManuallyPicked(false);
      setPaymentMethodId(getDefaultPaymentMethodId(paymentMethods));
      setDate(
        defaultDate
          ? format(parseLocalDate(defaultDate), 'yyyy-MM-dd')
          : format(new Date(), 'yyyy-MM-dd'),
      );
      setExpenseClass('non_essential');
      setUseEmergencyFund(false);
      setUseSinkingFund(false);
      setSinkingFundId(activeSinkingFunds[0]?.id || '');
      setVariableBillId(initialMatches.length === 1 ? initialMatches[0].id : '');
      setVariableBillManuallySet(false);
      setIsInstallment(false);
      setInstallmentMonths(2);
      setReceiptPath(null);
      setReceiptUrl('');
    }
    setReceiptError('');
    setReceiptLightboxOpen(false);
    setShowSaveTemplate(false);
    setTemplateName('');
    setTemplateMsg(null);
    setSplitEnabled(false);
    setSplitMode('group');
    setSplitTotalPeople(2);
    setSplitIncludeMe(true);
    setSplitGroupName('');
    setSplitEqual(true);
    setSplitParticipants([createSplitParticipant(participantSeqRef.current++)]);
    setSplitDueDate('');
    setSplitRefundManual(false);
    setSplitError('');
    setWalletError('');
    setShowCalc(false);
  }, [
    expense,
    wallets,
    categories,
    paymentMethods,
    activeVariableBills,
    activeSinkingFunds,
    defaultDate,
    isOpen,
  ]);

  useEffect(() => {
    if (!isOpen || isEditing || categoryManuallyPicked) return;
    const nextId =
      categoryRanking.suggestedCategoryId ||
      orderedCategories[0]?.id ||
      '';
    if (nextId && nextId !== categoryId) {
      setCategoryId(nextId);
      if (!variableBillManuallySet && !useEmergencyFund && !useSinkingFund) {
        const matches = activeVariableBills.filter(
          (b) => (b.category_id ?? b.categoryId) === nextId,
        );
        setVariableBillId(matches.length === 1 ? matches[0].id : '');
      }
    }
  }, [
    isOpen,
    isEditing,
    categoryManuallyPicked,
    categoryRanking.suggestedCategoryId,
    orderedCategories,
    categoryId,
    variableBillManuallySet,
    useEmergencyFund,
    useSinkingFund,
    activeVariableBills,
  ]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        if (receiptLightboxOpen) {
          e.stopPropagation();
          setReceiptLightboxOpen(false);
          return;
        }
        if (isSubmitting) return;
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose, receiptLightboxOpen, isSubmitting]);

  const handleApplyTemplate = (tpl) => {
    if (!tpl) return;
    setAmount(tpl.amount !== undefined && tpl.amount !== null ? String(tpl.amount) : '');
    setDescription(tpl.description || tpl.name || '');
    if (tpl.category_id && categories.some((c) => c.id === tpl.category_id)) {
      setCategoryManuallyPicked(true);
      setCategoryId(tpl.category_id);
    }
    if (tpl.payment_method_id && paymentMethods.some((p) => p.id === tpl.payment_method_id)) {
      setPaymentMethodId(tpl.payment_method_id);
    }
    if (tpl.expense_class) {
      setExpenseClass(tpl.expense_class === 'essential' ? 'essential' : 'non_essential');
    }
    setWalletError('');
  };

  const handleSaveAsTemplate = async () => {
    if (typeof onCreateTemplate !== 'function') return;
    const name = (templateName || description || '').trim();
    const numericAmount = Number(amount);
    if (!name) {
      setTemplateMsg({ type: 'error', text: 'Enter a name for this template.' });
      return;
    }
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      setTemplateMsg({ type: 'error', text: 'Enter an amount greater than zero first.' });
      return;
    }
    setSavingTemplate(true);
    setTemplateMsg(null);
    try {
      const res = await onCreateTemplate({
        name,
        amount: numericAmount,
        description: description.trim() || null,
        category_id: categoryId || null,
        payment_method_id: paymentMethodId || null,
        expense_class: effectiveExpenseClass,
      });
      if (res?.error) {
        setTemplateMsg({ type: 'error', text: res.error });
      } else {
        setTemplateMsg({ type: 'ok', text: `Saved "${name}" template` });
        setTemplateName('');
      }
    } finally {
      setSavingTemplate(false);
    }
  };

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
        expense?.id ||
        (typeof crypto !== 'undefined' && crypto.randomUUID
          ? crypto.randomUUID()
          : `tmp-${Date.now()}`);
      const res = await uploadReceipt(file, { userId: user.id, kind: 'expense', recordId });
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

  const handleCategoryChange = (nextCatId, manual = true) => {
    if (manual) {
      setCategoryManuallyPicked(true);
    }
    setCategoryId(nextCatId);
    if (!isEditing && !variableBillManuallySet && !useEmergencyFund && !useSinkingFund) {
      const matches = activeVariableBills.filter(
        (b) => (b.category_id ?? b.categoryId) === nextCatId,
      );
      if (matches.length === 1) {
        setVariableBillId(matches[0].id);
      } else {
        setVariableBillId('');
      }
    }
  };

  const handleVariableBillChange = (nextBillId) => {
    setVariableBillManuallySet(true);
    setVariableBillId(nextBillId);
    if (nextBillId) {
      setUseEmergencyFund(false);
      setUseSinkingFund(false);
      const matched = activeVariableBills.find((b) => b.id === nextBillId);
      const billCatId = matched?.category_id ?? matched?.categoryId;
      if (billCatId) {
        setCategoryManuallyPicked(true);
        setCategoryId(billCatId);
      }
    }
  };

  const handleToggleEmergencyFund = () => {
    setUseEmergencyFund((prev) => {
      const next = !prev;
      if (next) {
        setUseSinkingFund(false);
        setVariableBillId('');
      } else if (!isEditing && !variableBillManuallySet && matchingCategoryBills.length === 1) {
        setVariableBillId(matchingCategoryBills[0].id);
      }
      return next;
    });
  };

  const handleToggleSinkingFund = () => {
    setUseSinkingFund((prev) => {
      const next = !prev;
      if (next) {
        setUseEmergencyFund(false);
        setVariableBillId('');
        if (!sinkingFundId && selectableSinkingFunds[0]?.id) {
          setSinkingFundId(selectableSinkingFunds[0].id);
        }
      } else if (!isEditing && !variableBillManuallySet && matchingCategoryBills.length === 1) {
        setVariableBillId(matchingCategoryBills[0].id);
      }
      return next;
    });
  };

  const handleToggleInstallment = () => {
    setIsInstallment((prev) => {
      const next = !prev;
      if (next) {
        setSplitEnabled(false);
        setSplitError('');
      }
      return next;
    });
  };

  const handleToggleSplit = () => {
    setSplitEnabled((prev) => {
      const next = !prev;
      if (next) {
        setIsInstallment(false);
        setSplitError('');
        if (splitParticipants.length === 0) {
          setSplitParticipants([createSplitParticipant(participantSeqRef.current++)]);
        }
      } else {
        setSplitError('');
      }
      return next;
    });
  };

  const handleAddParticipant = () => {
    setSplitParticipants((prev) => [...prev, createSplitParticipant(participantSeqRef.current++)]);
  };

  const handleRemoveParticipant = (id) => {
    setSplitParticipants((prev) => (prev.length > 1 ? prev.filter((p) => p.id !== id) : prev));
  };

  const handleUpdateParticipant = (id, field, value) => {
    setSplitParticipants((prev) =>
      prev.map((p) => (p.id === id ? { ...p, [field]: value } : p)),
    );
  };

  const submitExpense = async (keepOpen = false) => {
    if (submitGuard.isInFlight || receiptUploading) return;

    const numericAmount = Number(amount);
    if (!numericAmount || numericAmount <= 0) {
      setWalletError('Enter an amount greater than zero.');
      amountInputRef.current?.focus();
      return;
    }

    const resolvedWalletId = isEditing
      ? expense.wallet_id
      : walletId || getPrimaryWalletId(wallets);
    if (!resolvedWalletId) {
      setWalletError('No active wallet is available. Please refresh and try again.');
      return;
    }
    if (useSinkingFund && !sinkingFundId) {
      setWalletError('Please select a sinking fund.');
      return;
    }
    if (!categoryId) {
      setWalletError('Please select a category.');
      return;
    }
    if (!paymentMethodId) {
      setWalletError('Please select a payment method.');
      return;
    }

    if (!isEditing && splitEnabled) {
      if (!splitResult || !splitResult.valid) {
        setSplitError(splitResult?.error || 'Please check the group split details.');
        return;
      }
    }

    if (!submitGuard.tryAcquire()) return;
    const mySeq = submitSeqRef.current + 1;
    submitSeqRef.current = mySeq;

    setWalletError('');
    setSplitError('');
    const saveAndAnother = Boolean(keepOpen && !isEditing);
    setSubmittingMode(saveAndAnother ? 'another' : 'save');

    try {
      if (paymentMethodId) {
        localStorage.setItem(LAST_PAYMENT_METHOD_KEY, String(paymentMethodId));
      }
    } catch {
      // ignore storage errors
    }

    const payload = {
      amount: numericAmount,
      description,
      wallet_id: resolvedWalletId,
      category_id: categoryId,
      payment_method_id: paymentMethodId,
      expense_date: date,
      expense_class: effectiveExpenseClass,
      variable_bill_id: useEmergencyFund || useSinkingFund ? null : variableBillId || null,
      use_emergency_fund: useEmergencyFund,
      sinking_fund_id: !useEmergencyFund && useSinkingFund ? sinkingFundId || null : null,
      receipt_path: receiptPath || null,
      is_installment: !isEditing && isInstallment,
      installment_months:
        !isEditing && isInstallment
          ? Math.min(60, Math.max(2, parseInt(installmentMonths, 10) || 2))
          : 1,
    };

    if (!isEditing && splitEnabled && splitResult?.valid) {
      payload._groupSplitDebts = splitResult.debts;
    }

    try {
      const result = saveAndAnother
        ? await onSave(payload, { keepOpen: true })
        : await onSave(payload);

      if (submitSeqRef.current === mySeq && saveAndAnother && result !== false && !result?.error) {
        setAmount('');
        setDescription('');
        setSplitEnabled(false);
        setSplitMode('group');
        setSplitTotalPeople(2);
        setSplitIncludeMe(true);
        setSplitGroupName('');
        setSplitEqual(true);
        setSplitParticipants([createSplitParticipant(participantSeqRef.current++)]);
        setSplitDueDate('');
        setSplitRefundManual(false);
        setSplitError('');
        setIsInstallment(false);
        setInstallmentMonths(2);
        setReceiptPath(null);
        setReceiptUrl('');
        setReceiptError('');
        setShowCalc(false);
        requestAnimationFrame(() => {
          amountInputRef.current?.focus();
        });
      }
    } finally {
      if (submitSeqRef.current === mySeq) {
        submitGuard.release();
        setSubmittingMode(null);
      }
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    submitExpense(false);
  };

  const handleOverlayClick = (e) => {
    if (e.target === e.currentTarget && !isSubmitting) {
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
              <h2 id={titleId}>{isEditing ? 'Edit Expense' : 'Add Expense'}</h2>
              <button
                type="button"
                className="ww-modal-close"
                onClick={onClose}
                disabled={isSubmitting}
                aria-label="Close modal"
              >
                <X size={18} strokeWidth={2.2} aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={handleSubmit} className="ww-expense-form">
              {!isEditing && Array.isArray(templates) && templates.length > 0 && (
                <div className="ww-tpl-strip" role="group" aria-label="Quick-fill templates">
                  <span className="ww-tpl-strip-label">
                    <Zap size={12} aria-hidden="true" />
                    <span>Templates</span>
                  </span>
                  <div className="ww-tpl-strip-chips">
                    {templates.map((tpl) => (
                      <button
                        key={tpl.id}
                        type="button"
                        className="ww-tpl-chip"
                        onClick={() => handleApplyTemplate(tpl)}
                        title={`Prefill ${tpl.name} (${formatCurrency(tpl.amount)})`}
                      >
                        <span>{tpl.name}</span>
                        <span className="ww-tpl-chip-amt tabular-nums">
                          {formatCurrency(tpl.amount)}
                        </span>
                      </button>
                    ))}
                  </div>
                </div>
              )}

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
                      ref={amountInputRef}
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
                <div className="ww-field-label-row">
                  <label htmlFor={categoryFieldId}>Category</label>
                  {isAutoSuggested && (
                    <span
                      className="ww-cat-auto-badge"
                      title={
                        categoryRanking.reason === 'memory'
                          ? 'Matched from your past expenses'
                          : 'Suggested from merchant keywords'
                      }
                    >
                      <Sparkles size={11} aria-hidden="true" />
                      <span>Auto</span>
                    </span>
                  )}
                </div>

                {quickPickCategories.length > 0 && (
                  <div
                    className="ww-cat-chips"
                    role="group"
                    aria-label="Quick-pick categories"
                  >
                    {quickPickCategories.map((c) => {
                      const isActive = categoryId === c.id;
                      const isSuggested =
                        !isEditing && categoryRanking.suggestedCategoryId === c.id;
                      return (
                        <button
                          key={c.id}
                          type="button"
                          className={`ww-cat-chip ${isActive ? 'active' : ''}`}
                          aria-pressed={isActive}
                          onClick={() => handleCategoryChange(c.id, true)}
                        >
                          <CategoryIcon
                            categoryName={c.name}
                            storedIcon={c.icon}
                            size={13}
                          />
                          <span>{c.name}</span>
                          {isSuggested && (
                            <span className="ww-cat-chip-auto">Auto</span>
                          )}
                        </button>
                      );
                    })}
                  </div>
                )}

                <select
                  id={categoryFieldId}
                  value={categoryId}
                  onChange={(e) => handleCategoryChange(e.target.value, true)}
                  required
                >
                  <option value="" disabled>
                    Select Category
                  </option>
                  {orderedCategories.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.name}
                    </option>
                  ))}
                </select>

                {matchingCategoryBills.length >= 2 && !useEmergencyFund && !useSinkingFund && (
                  <div
                    role="group"
                    aria-label="Link to Variable Bill"
                    style={{
                      display: 'flex',
                      flexWrap: 'wrap',
                      alignItems: 'center',
                      gap: '6px',
                      marginTop: '6px',
                    }}
                  >
                    <span
                      style={{
                        fontSize: '0.74rem',
                        fontWeight: 600,
                        color: 'var(--text-secondary, #98B3AA)',
                      }}
                    >
                      Link to Bill:
                    </span>
                    {matchingCategoryBills.map((bill) => {
                      const active = variableBillId === bill.id;
                      return (
                        <button
                          key={bill.id}
                          type="button"
                          onClick={() => handleVariableBillChange(bill.id)}
                          style={{
                            padding: '4px 10px',
                            borderRadius: '999px',
                            fontSize: '0.74rem',
                            fontWeight: 600,
                            cursor: 'pointer',
                            border: active
                              ? '1px solid #28C991'
                              : '1px solid rgba(255, 255, 255, 0.12)',
                            background: active
                              ? 'rgba(40, 201, 145, 0.18)'
                              : 'var(--bg-canvas, #09110F)',
                            color: active ? '#35D49A' : 'var(--text-secondary, #98B3AA)',
                          }}
                        >
                          {bill.description || bill.categories?.name || 'Bill'}
                        </button>
                      );
                    })}
                    <button
                      type="button"
                      onClick={() => handleVariableBillChange('')}
                      style={{
                        padding: '4px 10px',
                        borderRadius: '999px',
                        fontSize: '0.74rem',
                        fontWeight: 600,
                        cursor: 'pointer',
                        border: !variableBillId
                          ? '1px solid rgba(255, 255, 255, 0.28)'
                          : '1px solid rgba(255, 255, 255, 0.1)',
                        background: !variableBillId
                          ? 'rgba(255, 255, 255, 0.08)'
                          : 'var(--bg-canvas, #09110F)',
                        color: !variableBillId
                          ? 'var(--text-primary, #EEF6F1)'
                          : 'var(--text-secondary, #98B3AA)',
                      }}
                    >
                      None
                    </button>
                  </div>
                )}
              </div>

              <div className="ww-installment-card">
                <div className="ww-installment-header">
                  <div className="ww-installment-label-wrap">
                    <ShieldCheck
                      size={15}
                      strokeWidth={2.2}
                      style={{ color: '#B4A8FC' }}
                      aria-hidden="true"
                    />
                    <label htmlFor={efSwitchId} className="ww-installment-label">
                      Paid from Emergency Fund
                    </label>
                  </div>

                  <button
                    id={efSwitchId}
                    type="button"
                    role="switch"
                    aria-checked={useEmergencyFund}
                    className={`ww-switch ${useEmergencyFund ? 'active' : ''}`}
                    onClick={handleToggleEmergencyFund}
                  >
                    <motion.span
                      className="ww-switch-thumb"
                      layout
                      transition={{ type: 'spring', stiffness: 520, damping: 34 }}
                    />
                  </button>
                </div>
              </div>

              <div className="ww-installment-card">
                <div className="ww-installment-header">
                  <div className="ww-installment-label-wrap">
                    <PiggyBank
                      size={15}
                      strokeWidth={2.2}
                      style={{ color: '#35D49A' }}
                      aria-hidden="true"
                    />
                    <label htmlFor={sfSwitchId} className="ww-installment-label">
                      Paid from Sinking Fund
                    </label>
                  </div>

                  <button
                    id={sfSwitchId}
                    type="button"
                    role="switch"
                    aria-checked={useSinkingFund}
                    disabled={selectableSinkingFunds.length === 0 && !useSinkingFund}
                    className={`ww-switch ${useSinkingFund ? 'active' : ''}`}
                    style={
                      selectableSinkingFunds.length === 0 && !useSinkingFund
                        ? { opacity: 0.45, cursor: 'not-allowed' }
                        : undefined
                    }
                    onClick={handleToggleSinkingFund}
                  >
                    <motion.span
                      className="ww-switch-thumb"
                      layout
                      transition={{ type: 'spring', stiffness: 520, damping: 34 }}
                    />
                  </button>
                </div>

                {useSinkingFund && (
                  <div className="ww-field ww-installment-months-field">
                    <label htmlFor={sfSelectId}>Sinking Fund</label>
                    <select
                      id={sfSelectId}
                      value={sinkingFundId}
                      onChange={(e) => setSinkingFundId(e.target.value)}
                      required
                    >
                      <option value="">Select a sinking fund...</option>
                      {selectableSinkingFunds.map((sf) => (
                        <option key={sf.id} value={sf.id}>
                          {sf.name}
                        </option>
                      ))}
                    </select>
                  </div>
                )}
              </div>

              <p
                role="status"
                style={{
                  margin: 0,
                  fontSize: '0.76rem',
                  fontWeight: 600,
                  color: useEmergencyFund
                    ? '#B4A8FC'
                    : useSinkingFund
                      ? '#35D49A'
                      : 'var(--text-secondary, #98B3AA)',
                }}
              >
                {routingHint}
              </p>

              {isLinkedRecurring && (
                <div className="ww-field">
                  <label>Budget Classification</label>
                  <div
                    className={`ww-class-btn ${
                      effectiveExpenseClass === 'essential' ? 'is-essential' : 'is-wants'
                    }`}
                    style={{ cursor: 'default', justifyContent: 'space-between' }}
                  >
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                      {effectiveExpenseClass === 'essential' ? (
                        <ShieldCheck size={14} aria-hidden="true" />
                      ) : (
                        <Sparkles size={14} aria-hidden="true" />
                      )}
                      <span>
                        Linked to {variableBillId || expense?.variable_bill_id ? 'Variable Bill' : 'Recurring'} •{' '}
                        {effectiveExpenseClass === 'essential' ? 'Essential' : 'Non-Essential'}
                      </span>
                    </span>
                    <span style={{ fontSize: '0.72rem', opacity: 0.8 }}>
                      Managed in Recurring
                    </span>
                  </div>
                </div>
              )}

              {activeVariableBills.length > 0 && (
                <div className="ww-field">
                  <label htmlFor={variableBillFieldId}>
                    <Gauge size={13} className="ww-inline-icon" aria-hidden="true" /> Counts toward
                    Variable Bill (optional)
                  </label>
                  <select
                    id={variableBillFieldId}
                    value={variableBillId}
                    disabled={useEmergencyFund || useSinkingFund}
                    onChange={(e) => handleVariableBillChange(e.target.value)}
                  >
                    <option value="">None (regular expense)</option>
                    {activeVariableBills.map((vb) => (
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
                  <div className="ww-field-label-row">
                    <label htmlFor={dateFieldId}>Date</label>
                    <div className="ww-date-pills" role="group" aria-label="Quick date shortcuts">
                      <button
                        type="button"
                        className={`ww-date-pill ${date === todayStr ? 'active' : ''}`}
                        onClick={() => setDate(todayStr)}
                        aria-pressed={date === todayStr}
                      >
                        Today
                      </button>
                      <button
                        type="button"
                        className={`ww-date-pill ${date === yesterdayStr ? 'active' : ''}`}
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

              {isEditing && (expense.installment_group_id || (expense.installment_index && expense.installment_total)) && (
                <div
                  className="ww-date-warning"
                  role="note"
                  style={{
                    background: 'rgba(142, 124, 248, 0.1)',
                    borderColor: 'rgba(142, 124, 248, 0.28)',
                    color: '#B4A8FC',
                  }}
                >
                  <Layers size={15} aria-hidden="true" />
                  <span>
                    Part of an installment plan
                    {expense.installment_index && expense.installment_total
                      ? ` (${expense.installment_index}/${expense.installment_total})`
                      : ''}
                    . Edits here apply to this month only; use the Installments panel to update all months.
                  </span>
                </div>
              )}

              {!isEditing && (
                <div className="ww-installment-card ww-split-card">
                  <div className="ww-installment-header">
                    <div className="ww-installment-label-wrap">
                      <Users
                        size={15}
                        strokeWidth={2.2}
                        style={{ color: '#35D49A' }}
                        aria-hidden="true"
                      />
                      <label htmlFor={splitSwitchId} className="ww-installment-label">
                        Split with group (track via Debts)
                      </label>
                    </div>

                    <button
                      id={splitSwitchId}
                      type="button"
                      role="switch"
                      aria-checked={splitEnabled}
                      className={`ww-switch ${splitEnabled ? 'active' : ''}`}
                      onClick={handleToggleSplit}
                    >
                      <motion.span
                        className="ww-switch-thumb"
                        layout
                        transition={{ type: 'spring', stiffness: 520, damping: 34 }}
                      />
                    </button>
                  </div>

                  <AnimatePresence initial={false}>
                    {splitEnabled && (
                      <motion.div
                        className="ww-installment-months"
                        initial={{ opacity: 0, height: 0 }}
                        animate={{ opacity: 1, height: 'auto' }}
                        exit={{ opacity: 0, height: 0 }}
                        transition={{ duration: 0.18 }}
                      >
                        <div className="ww-split-body">
                          <div className="ww-class-toggle" role="group" aria-label="Split mode">
                            <button
                              type="button"
                              className={`ww-split-seg-btn ${splitMode === 'group' ? 'active' : ''}`}
                              aria-pressed={splitMode === 'group'}
                              onClick={() => {
                                setSplitMode('group');
                                setSplitError('');
                              }}
                            >
                              1 Group Debt
                            </button>
                            <button
                              type="button"
                              className={`ww-split-seg-btn ${splitMode === 'people' ? 'active' : ''}`}
                              aria-pressed={splitMode === 'people'}
                              onClick={() => {
                                setSplitMode('people');
                                setSplitError('');
                              }}
                            >
                              Per Person
                            </button>
                          </div>

                          {splitMode === 'group' ? (
                            <>
                              <div className="ww-field">
                                <label htmlFor={splitPeopleCountId}>Total People</label>
                                <div className="ww-split-count-row">
                                  <div className="ww-split-chips" role="group" aria-label="People count shortcuts">
                                    {GROUP_COUNT_CHIPS.map((n) => (
                                      <button
                                        key={n}
                                        type="button"
                                        className={`ww-split-chip tabular-nums ${
                                          Number(splitTotalPeople) === n ? 'active' : ''
                                        }`}
                                        aria-pressed={Number(splitTotalPeople) === n}
                                        onClick={() => setSplitTotalPeople(n)}
                                      >
                                        {n}
                                      </button>
                                    ))}
                                  </div>
                                  <input
                                    id={splitPeopleCountId}
                                    type="number"
                                    min="2"
                                    max="20"
                                    value={splitTotalPeople}
                                    onChange={(e) => setSplitTotalPeople(e.target.value)}
                                    className="ww-split-count-input tabular-nums"
                                  />
                                </div>
                              </div>

                              <label className="ww-split-checkbox">
                                <input
                                  type="checkbox"
                                  checked={splitIncludeMe}
                                  onChange={(e) => setSplitIncludeMe(e.target.checked)}
                                />
                                <span>Include my share</span>
                              </label>

                              <div className="ww-field">
                                <label htmlFor={splitGroupLabelId}>Group label (optional)</label>
                                <input
                                  id={splitGroupLabelId}
                                  type="text"
                                  value={splitGroupName}
                                  onChange={(e) => setSplitGroupName(e.target.value)}
                                  placeholder="e.g. Barkada Dinner"
                                />
                              </div>
                            </>
                          ) : (
                            <>
                              <div className="ww-split-subrow">
                                <div className="ww-split-mini-toggle" role="group" aria-label="Split calculation">
                                  <button
                                    type="button"
                                    className={`ww-split-chip ${splitEqual ? 'active' : ''}`}
                                    aria-pressed={splitEqual}
                                    onClick={() => {
                                      setSplitEqual(true);
                                      setSplitError('');
                                    }}
                                  >
                                    Equal
                                  </button>
                                  <button
                                    type="button"
                                    className={`ww-split-chip ${!splitEqual ? 'active' : ''}`}
                                    aria-pressed={!splitEqual}
                                    onClick={() => {
                                      setSplitEqual(false);
                                      setSplitError('');
                                    }}
                                  >
                                    Custom
                                  </button>
                                </div>

                                <label className="ww-split-checkbox">
                                  <input
                                    type="checkbox"
                                    checked={splitIncludeMe}
                                    onChange={(e) => setSplitIncludeMe(e.target.checked)}
                                  />
                                  <span>Include my share</span>
                                </label>
                              </div>

                              <div className="ww-split-people-list">
                                {splitParticipants.map((p, idx) => {
                                  const autoShare =
                                    splitEqual && splitResult?.valid && splitResult.debts[idx]
                                      ? splitResult.debts[idx].amount
                                      : null;
                                  return (
                                    <div key={p.id} className="ww-split-person-row">
                                      <input
                                        type="text"
                                        placeholder={`Person ${idx + 1} name`}
                                        value={p.name}
                                        onChange={(e) =>
                                          handleUpdateParticipant(p.id, 'name', e.target.value)
                                        }
                                        aria-label={`Person ${idx + 1} name`}
                                      />
                                      {splitEqual ? (
                                        <span className="ww-split-auto-amt tabular-nums">
                                          {autoShare != null ? formatCurrency(autoShare) : '—'}
                                        </span>
                                      ) : (
                                        <input
                                          type="number"
                                          min="0.01"
                                          step="0.01"
                                          placeholder="₱ 0.00"
                                          value={p.amount}
                                          onChange={(e) =>
                                            handleUpdateParticipant(p.id, 'amount', e.target.value)
                                          }
                                          aria-label={`Person ${idx + 1} amount`}
                                          className="ww-split-person-amt tabular-nums"
                                        />
                                      )}
                                      <button
                                        type="button"
                                        className="ww-split-remove-btn"
                                        onClick={() => handleRemoveParticipant(p.id)}
                                        disabled={splitParticipants.length <= 1}
                                        aria-label={`Remove person ${idx + 1}`}
                                      >
                                        <Trash2 size={14} aria-hidden="true" />
                                      </button>
                                    </div>
                                  );
                                })}
                                <button
                                  type="button"
                                  className="ww-split-add-btn"
                                  onClick={handleAddParticipant}
                                >
                                  <Plus size={14} aria-hidden="true" />
                                  <span>Add person</span>
                                </button>
                              </div>
                            </>
                          )}

                          <div className="ww-form-row">
                            <div className="ww-field">
                              <label htmlFor={splitDueDateId}>Due date (optional)</label>
                              <input
                                id={splitDueDateId}
                                type="date"
                                value={splitDueDate}
                                onChange={(e) => setSplitDueDate(e.target.value)}
                              />
                            </div>
                            <div className="ww-field">
                              <label htmlFor={splitRefundId}>When paid back, refund into</label>
                              <select
                                id={splitRefundId}
                                value={splitRefundAllocation}
                                onChange={(e) => {
                                  setSplitRefundManual(true);
                                  setSplitRefundAllocation(e.target.value);
                                }}
                              >
                                {SPLIT_REFUND_OPTIONS.map((opt) => (
                                  <option key={opt.value} value={opt.value}>
                                    {opt.label}
                                  </option>
                                ))}
                              </select>
                            </div>
                          </div>

                          {splitResult?.valid ? (
                            <div className="ww-split-summary tabular-nums" role="status">
                              <span>
                                Your share: <strong>{formatCurrency(fromCents(splitResult.myShareCents))}</strong>
                              </span>
                              <span aria-hidden="true">·</span>
                              <span>
                                {splitMode === 'group' ? 'Owed to you' : 'Total owed'}:{' '}
                                <strong className="is-owed">
                                  {formatCurrency(fromCents(splitResult.othersTotalCents))}
                                </strong>
                              </span>
                            </div>
                          ) : (
                            (splitError || (Number(amount) > 0 && splitResult?.error)) && (
                              <p className="ww-form-error" role="alert">
                                {splitError || splitResult?.error}
                              </p>
                            )
                          )}
                        </div>
                      </motion.div>
                    )}
                  </AnimatePresence>
                </div>
              )}

              {!isEditing && (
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
                      onClick={handleToggleInstallment}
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
                          {Number(amount) > 0 && Number(installmentMonths) >= 2 && (
                            <p
                              style={{
                                margin: '6px 0 0',
                                fontSize: '0.75rem',
                                color: '#B4A8FC',
                                fontWeight: 600,
                              }}
                            >
                              {parseInt(installmentMonths, 10) || 2} monthly charges · Total{' '}
                              {formatCurrency(
                                Number(amount) * (parseInt(installmentMonths, 10) || 2),
                              )}
                            </p>
                          )}
                        </div>
                      </motion.div>
                    )}
                  </AnimatePresence>
                </div>
              )}

              <div className="ww-field">
                <div className="ww-field-label-row">
                  <label>Receipt Photo (optional, max 5 MB)</label>
                  <button
                    type="button"
                    className="ww-date-pill"
                    disabled={receiptUploading}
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
                      <span className="ww-receipt-hint">
                        <ImageIcon size={13} style={{ marginRight: 4, verticalAlign: -2 }} aria-hidden="true" />
                        Receipt attached
                      </span>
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

              {typeof onCreateTemplate === 'function' && (
                <div className="ww-tpl-save-box">
                  <div className="ww-field-label-row">
                    <button
                      type="button"
                      className="ww-tpl-save-toggle"
                      onClick={() => {
                        setShowSaveTemplate((prev) => !prev);
                        setTemplateMsg(null);
                        if (!templateName && description) setTemplateName(description);
                      }}
                    >
                      <BookmarkPlus size={14} aria-hidden="true" />
                      <span>{showSaveTemplate ? 'Hide Save as Template' : 'Save as Template'}</span>
                    </button>
                  </div>
                  {showSaveTemplate && (
                    <div className="ww-tpl-save-row">
                      <input
                        type="text"
                        value={templateName}
                        onChange={(e) => setTemplateName(e.target.value)}
                        placeholder="Template name (e.g. Morning Coffee)"
                        aria-label="Template name"
                      />
                      <button
                        type="button"
                        className="ww-btn-save-another"
                        disabled={savingTemplate}
                        onClick={handleSaveAsTemplate}
                      >
                        {savingTemplate ? 'Saving...' : 'Save'}
                      </button>
                    </div>
                  )}
                  {templateMsg && (
                    <p
                      className={templateMsg.type === 'error' ? 'ww-form-error' : 'ww-receipt-ok'}
                      role="status"
                    >
                      {templateMsg.text}
                    </p>
                  )}
                </div>
              )}

              {walletError && (
                <p className="ww-form-error" role="alert">
                  {walletError}
                </p>
              )}

              <div className="ww-modal-actions">
                <button
                  type="button"
                  onClick={onClose}
                  className="ww-btn-cancel"
                  disabled={isSubmitting}
                >
                  Cancel
                </button>
                {!isEditing && (
                  <button
                    type="button"
                    onClick={() => submitExpense(true)}
                    className="ww-btn-save-another"
                    disabled={receiptUploading || isSubmitting}
                  >
                    {submittingMode === 'another' ? 'Saving...' : 'Save & Add Another'}
                  </button>
                )}
                <button
                  type="submit"
                  className="ww-btn-save"
                  disabled={receiptUploading || isSubmitting}
                >
                  {submittingMode === 'save'
                    ? 'Saving...'
                    : isEditing
                      ? 'Save Changes'
                      : 'Save Expense'}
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

export default ExpenseForm;
