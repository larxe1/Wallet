import React, { useState, useEffect, useMemo } from 'react';
import { format } from 'date-fns';
import { motion } from 'motion/react';
import {
  Plus,
  Trash2,
  GripVertical,
  CreditCard,
  Tag,
  Sparkles,
  Landmark,
  Banknote
} from 'lucide-react';
import { useCategories } from '../hooks/useCategories';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useDashboard } from '../hooks/useDashboard';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useExpenses } from '../hooks/useExpenses';
import { useIncome } from '../hooks/useIncome';
import { useRecurring } from '../hooks/useRecurring';
import { useFeedback } from '../context/FeedbackContext';
import { todayLocalYmd } from '../utils/budgetMath';
import {
  LEDGER_START_MONTH,
  LEDGER_START_YEAR,
  clampToLedgerStart,
} from '../utils/ledgerStart';
import CategoryForm from '../components/CategoryForm';
import CategoryIcon from '../components/CategoryIcon';
import MonthSelector from '../components/MonthSelector';
import AiExportModal from '../components/AiExportModal';
import './Settings.css';

const DEFAULT_CATEGORIES = [
  { name: 'Rent', icon: 'home', sort_order: 1 },
  { name: 'Restaurant', icon: 'restaurant', sort_order: 2 },
  { name: 'Grocery', icon: 'grocery', sort_order: 3 },
  { name: 'Subscription', icon: 'subscription', sort_order: 4 },
  { name: 'Transportation', icon: 'transit', sort_order: 5 },
  { name: 'Work/School', icon: 'work', sort_order: 6 },
  { name: 'Bills', icon: 'bills', sort_order: 7 },
  { name: 'Household Items', icon: 'household', sort_order: 8 },
  { name: 'Technology', icon: 'tech', sort_order: 9 },
  { name: 'Healthcare', icon: 'health', sort_order: 10 },
  { name: 'Service', icon: 'service', sort_order: 11 },
  { name: 'Clothing', icon: 'clothing', sort_order: 12 }
];

const Settings = () => {
  const { categories, addCategory, deleteCategory } = useCategories();
  const {
    paymentMethods,
    addPaymentMethod,
    deletePaymentMethod,
    updatePaymentMethodOrder
  } = usePaymentMethods();
  const { showToast, confirm } = useFeedback();

  const [showCategoryForm, setShowCategoryForm] = useState(false);
  const [isSeeding, setIsSeeding] = useState(false);

  // AI Finance Export state & data
  const currentDate = new Date();
  const initialExportPeriod = clampToLedgerStart(
    currentDate.getMonth(),
    currentDate.getFullYear(),
  );
  const [exportMonth, setExportMonth] = useState(initialExportPeriod.month);
  const [exportYear, setExportYear] = useState(initialExportPeriod.year);
  const [showAiExport, setShowAiExport] = useState(false);

  const { fetchDashboardData, data: dashboardData, loading: dashLoading } = useDashboard();
  const { expenses: monthExpenses } = useExpenses(exportMonth, exportYear);
  const { income: monthIncome } = useIncome(exportMonth, exportYear);
  const { recurring } = useRecurring();
  const { budgetSettings, sinkingFunds, computePlan } = useBudgetPlan(
    exportMonth,
    exportYear,
  );

  useEffect(() => {
    fetchDashboardData(exportMonth, exportYear, 'monthly');
  }, [exportMonth, exportYear, fetchDashboardData]);

  const exportPlan = useMemo(
    () =>
      computePlan({
        monthExpenses,
        monthIncome,
        allIncome: dashboardData?.allIncome,
        allExpenses: dashboardData?.allExpenses,
        recurring,
        todayYmd: todayLocalYmd(),
      }),
    [
      computePlan,
      monthExpenses,
      monthIncome,
      dashboardData?.allIncome,
      dashboardData?.allExpenses,
      recurring,
    ],
  );

  const exportPeriodLabel = useMemo(
    () => format(new Date(exportYear, exportMonth, 1), 'MMM yyyy'),
    [exportYear, exportMonth],
  );

  // Drag and Drop state
  const [draggedIdx, setDraggedIdx] = useState(null);
  const [dragOverIdx, setDragOverIdx] = useState(null);

  // Payment Method state
  const [pmType, setPmType] = useState('credit');
  const [pmDetails, setPmDetails] = useState('');
  const [pmBank, setPmBank] = useState('');
  const [pmNetwork, setPmNetwork] = useState('Visa');

  const handleAddPaymentMethod = async (e) => {
    if (e) e.preventDefault();
    const trimmedDetails = pmDetails.trim();
    if (!trimmedDetails) {
      showToast(
        pmType === 'credit'
          ? 'Enter the card last 4 digits'
          : 'Enter a bank or app name',
        'warning'
      );
      return;
    }

    let label = '';
    if (pmType === 'credit') {
      const bankStr = pmBank.trim() ? `${pmBank.trim()} ` : '';
      label = `Credit • ${bankStr}${pmNetwork} ${trimmedDetails}`;
    } else if (pmType === 'debit') {
      label = `Debit (${trimmedDetails})`;
    } else {
      label = trimmedDetails;
    }

    const res = await addPaymentMethod({ type: pmType, label });
    if (res?.error) {
      showToast(`Failed to add payment method: ${res.error}`, 'error');
      return;
    }
    setPmDetails('');
    setPmBank('');
    showToast('Payment method added', 'success');
  };

  const handleDeletePaymentMethod = async (pm) => {
    const confirmed = await confirm({
      title: 'Delete Payment Method',
      message: `Remove "${pm.label}" from your payment methods?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger'
    });
    if (!confirmed) return;

    const res = await deletePaymentMethod(pm.id);
    if (res?.error) {
      showToast(`Failed to delete payment method: ${res.error}`, 'error');
    } else {
      showToast('Payment method deleted', 'success');
    }
  };

  const handleDeleteCategory = async (cat) => {
    if (cat.is_default) return;
    const confirmed = await confirm({
      title: 'Delete Category',
      message: `Remove category "${cat.name}"?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger'
    });
    if (!confirmed) return;

    const res = await deleteCategory(cat.id);
    if (res?.error) {
      showToast(`Failed to delete category: ${res.error}`, 'error');
    } else {
      showToast(`Category "${cat.name}" deleted`, 'success');
    }
  };

  const handleSeedCategories = async () => {
    if (isSeeding) return;
    setIsSeeding(true);
    try {
      // 1. Clean up any duplicates
      const categoryCounts = {};
      for (const c of categories) {
        const lowerName = c.name.toLowerCase();
        if (!categoryCounts[lowerName]) {
          categoryCounts[lowerName] = [];
        }
        categoryCounts[lowerName].push(c);
      }

      let removedCount = 0;
      for (const name in categoryCounts) {
        const copies = categoryCounts[name];
        if (copies.length > 1) {
          for (let i = 1; i < copies.length; i++) {
            const delRes = await deleteCategory(copies[i].id);
            if (!delRes?.error) removedCount += 1;
          }
        }
      }

      // 2. Add any missing default categories
      const remainingNames = new Set(categories.map((c) => c.name.toLowerCase()));
      let addedCount = 0;
      for (const c of DEFAULT_CATEGORIES) {
        if (!remainingNames.has(c.name.toLowerCase())) {
          const addRes = await addCategory(c);
          if (!addRes?.error) addedCount += 1;
        }
      }

      if (addedCount > 0 || removedCount > 0) {
        const parts = [];
        if (addedCount > 0) parts.push(`${addedCount} added`);
        if (removedCount > 0) parts.push(`${removedCount} duplicates cleaned`);
        showToast(`Categories synced (${parts.join(', ')})`, 'success');
      } else {
        showToast('Default categories are already up to date', 'info');
      }
    } finally {
      setIsSeeding(false);
    }
  };

  // Drag and drop handlers
  const handleDragStart = (e, index) => {
    setDraggedIdx(index);
    e.dataTransfer.effectAllowed = 'move';
  };

  const handleDragOver = (e, index) => {
    e.preventDefault();
    if (dragOverIdx !== index) {
      setDragOverIdx(index);
    }
  };

  const handleDrop = async (e, targetIdx) => {
    e.preventDefault();
    setDragOverIdx(null);
    if (draggedIdx === null || draggedIdx === targetIdx) {
      setDraggedIdx(null);
      return;
    }

    const newItems = [...paymentMethods];
    const [movedItem] = newItems.splice(draggedIdx, 1);
    newItems.splice(targetIdx, 0, movedItem);

    setDraggedIdx(null);
    const res = await updatePaymentMethodOrder(newItems.map((pm) => pm.id));
    if (res?.error) {
      showToast(`Failed to reorder payment methods: ${res.error}`, 'error');
    } else {
      showToast('Payment method order saved', 'success');
    }
  };

  const handleDragEnd = () => {
    setDraggedIdx(null);
    setDragOverIdx(null);
  };

  const renderPmIcon = (type) => {
    if (type === 'credit') return <CreditCard size={13} aria-hidden="true" />;
    if (type === 'debit') return <Landmark size={13} aria-hidden="true" />;
    return <Banknote size={13} aria-hidden="true" />;
  };

  return (
    <div className="settings-page">
      <header className="set-header">
        <h1>Settings</h1>
      </header>

      <div className="set-grid">
        {/* Payment Methods Section */}
        <section className="set-section set-section--full" aria-labelledby="settings-pm-heading">
          <div className="set-section-head">
            <div className="set-section-title">
              <span className="set-section-icon set-section-icon--violet" aria-hidden="true">
                <CreditCard size={17} />
              </span>
              <h2 id="settings-pm-heading">Payment Methods</h2>
            </div>
            <span className="set-count-pill">{paymentMethods.length}</span>
          </div>

          <div className="set-card">
            <div className="set-list set-pm-list">
              {paymentMethods.length === 0 ? (
                <p className="set-empty-note">No payment methods configured yet.</p>
              ) : (
                paymentMethods.map((pm, idx) => (
                  <div
                    key={pm.id}
                    className={`set-pm-item ${draggedIdx === idx ? 'is-dragging' : ''} ${
                      dragOverIdx === idx && draggedIdx !== idx ? 'is-drag-over' : ''
                    }`}
                    draggable
                    onDragStart={(e) => handleDragStart(e, idx)}
                    onDragOver={(e) => handleDragOver(e, idx)}
                    onDrop={(e) => handleDrop(e, idx)}
                    onDragEnd={handleDragEnd}
                  >
                    <div className="set-item-left">
                      <span className="set-drag-handle" aria-hidden="true" title="Drag to reorder">
                        <GripVertical size={16} />
                      </span>
                      <span className={`set-pm-badge set-pm-badge--${pm.type || 'cash'}`}>
                        {renderPmIcon(pm.type)}
                        <span>{pm.type}</span>
                      </span>
                      <span className="set-item-name">{pm.label}</span>
                    </div>
                    <button
                      type="button"
                      className="set-icon-btn set-icon-btn--delete"
                      onClick={() => handleDeletePaymentMethod(pm)}
                      aria-label={`Delete payment method ${pm.label}`}
                      title="Delete payment method"
                    >
                      <Trash2 size={15} />
                    </button>
                  </div>
                ))
              )}
            </div>

            <form className="set-inline-box set-pm-form" onSubmit={handleAddPaymentMethod}>
              <div className="set-pm-fields">
                <select
                  className="set-select"
                  aria-label="Payment method type"
                  value={pmType}
                  onChange={(e) => setPmType(e.target.value)}
                >
                  <option value="credit">Credit Card</option>
                  <option value="debit">Debit Card</option>
                  <option value="cash">Cash / E-Wallet</option>
                </select>

                {pmType === 'credit' ? (
                  <>
                    <input
                      type="text"
                      className="set-input"
                      placeholder="Bank (e.g. BPI)"
                      aria-label="Issuing bank"
                      value={pmBank}
                      onChange={(e) => setPmBank(e.target.value)}
                    />
                    <select
                      className="set-select"
                      aria-label="Card network"
                      value={pmNetwork}
                      onChange={(e) => setPmNetwork(e.target.value)}
                    >
                      <option value="Visa">Visa</option>
                      <option value="Mastercard">Mastercard</option>
                      <option value="Amex">Amex</option>
                    </select>
                    <input
                      type="text"
                      className="set-input"
                      placeholder="Last 4 digits"
                      aria-label="Last 4 digits"
                      value={pmDetails}
                      onChange={(e) => setPmDetails(e.target.value)}
                      maxLength={4}
                    />
                  </>
                ) : (
                  <input
                    type="text"
                    className="set-input set-input--wide"
                    placeholder="Bank or App Name"
                    aria-label="Bank or app name"
                    value={pmDetails}
                    onChange={(e) => setPmDetails(e.target.value)}
                  />
                )}

                <button type="submit" className="set-primary-btn">
                  <Plus size={15} strokeWidth={2.4} aria-hidden="true" />
                  <span>Add</span>
                </button>
              </div>
            </form>
          </div>
        </section>

        {/* Categories Section */}
        <section
          className="set-section set-section--full"
          aria-labelledby="settings-categories-heading"
        >
          <div className="set-section-head">
            <div className="set-section-title">
              <span className="set-section-icon set-section-icon--emerald" aria-hidden="true">
                <Tag size={17} />
              </span>
              <h2 id="settings-categories-heading">Categories</h2>
              <span className="set-count-pill">{categories.length}</span>
            </div>

            <div className="set-cat-actions">
              <button
                type="button"
                className="set-primary-btn"
                onClick={() => setShowCategoryForm(true)}
              >
                <Plus size={15} strokeWidth={2.4} aria-hidden="true" />
                <span>Category</span>
              </button>
              <button
                type="button"
                className="set-secondary-btn"
                onClick={handleSeedCategories}
                disabled={isSeeding}
              >
                <Sparkles size={15} aria-hidden="true" />
                <span>{isSeeding ? 'Syncing...' : 'Seed Defaults'}</span>
              </button>
            </div>
          </div>

          <div className="set-card set-categories-grid">
            {categories.map((cat, idx) => (
              <motion.div
                key={cat.id}
                className="set-category-chip"
                initial={{ opacity: 0, scale: 0.96 }}
                animate={{ opacity: 1, scale: 1 }}
                transition={{
                  duration: 0.18,
                  delay: Math.min(idx * 0.015, 0.18),
                  ease: [0.16, 1, 0.3, 1]
                }}
              >
                <span className="set-cat-emoji-badge" aria-hidden="true">
                  <CategoryIcon categoryName={cat.name} storedIcon={cat.icon} size={15} />
                </span>
                <span className="set-cat-name">{cat.name}</span>
                {cat.is_default ? (
                  <span className="set-cat-default-tag">Default</span>
                ) : (
                  <button
                    type="button"
                    className="set-cat-delete"
                    onClick={() => handleDeleteCategory(cat)}
                    aria-label={`Delete category ${cat.name}`}
                    title="Delete category"
                  >
                    <Trash2 size={13} />
                  </button>
                )}
              </motion.div>
            ))}
          </div>
        </section>

        {/* AI Finance Export Section */}
        <section
          className="set-section set-section--full"
          aria-labelledby="settings-ai-export-heading"
        >
          <div className="set-section-head">
            <div className="set-section-title">
              <span className="set-section-icon set-section-icon--violet" aria-hidden="true">
                <Sparkles size={17} />
              </span>
              <h2 id="settings-ai-export-heading">AI Finance Export</h2>
            </div>
          </div>

          <div className="set-card set-ai-export-card">
            <div className="set-ai-export-body">
              <div className="set-ai-export-copy">
                <h3>Monthly Financial Snapshot</h3>
                <p>
                  Generate a structured Markdown or PDF summary of your cash on hand, budget plan,
                  sinking funds, recurring bills, and transactions for Gemini or AI analysis.
                </p>
              </div>

              <div className="set-ai-export-controls">
                <MonthSelector
                  month={exportMonth}
                  year={exportYear}
                  minMonth={LEDGER_START_MONTH}
                  minYear={LEDGER_START_YEAR}
                  onChange={(m, y) => {
                    setExportMonth(m);
                    setExportYear(y);
                  }}
                />
                <button
                  type="button"
                  className="set-primary-btn"
                  onClick={() => setShowAiExport(true)}
                  disabled={dashLoading && !dashboardData}
                >
                  <Sparkles size={15} aria-hidden="true" />
                  <span>{dashLoading && !dashboardData ? 'Loading...' : 'Export for AI'}</span>
                </button>
              </div>
            </div>
          </div>
        </section>
      </div>

      <CategoryForm
        isOpen={showCategoryForm}
        onClose={() => setShowCategoryForm(false)}
        onSave={async (data) => {
          const res = await addCategory(data);
          if (res?.error) {
            showToast(`Failed to add category: ${res.error}`, 'error');
            return;
          }
          showToast(`Category "${data.name}" added`, 'success');
          setShowCategoryForm(false);
        }}
      />

      <AiExportModal
        isOpen={showAiExport}
        onClose={() => setShowAiExport(false)}
        periodLabel={exportPeriodLabel}
        plan={exportPlan}
        budgetSettings={budgetSettings}
        cashOnHand={dashboardData?.cashOnHand}
        recurring={recurring}
        sinkingFunds={sinkingFunds}
        monthExpenses={monthExpenses}
        monthIncome={monthIncome}
        categories={categories}
      />
    </div>
  );
};

export default Settings;
