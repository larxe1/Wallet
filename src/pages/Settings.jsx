import React, { useState, useEffect, useMemo, useRef } from 'react';
import { format } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import {
  Plus,
  Trash2,
  GripVertical,
  CreditCard,
  Tag,
  Sparkles,
  Landmark,
  Banknote,
  Pencil,
  GitMerge,
  CalendarClock,
  ShieldCheck,
  Download,
  FileJson,
  CheckCircle2,
  AlertTriangle,
  Bell,
  BellOff,
  X,
  DatabaseBackup,
  FileSpreadsheet,
  Zap,
} from 'lucide-react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { useCategories } from '../hooks/useCategories';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useWallets } from '../hooks/useWallets';
import { useExpenseTemplates } from '../hooks/useExpenseTemplates';
import { useDashboard } from '../hooks/useDashboard';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useExpenses } from '../hooks/useExpenses';
import { useIncome } from '../hooks/useIncome';
import { useRecurring } from '../hooks/useRecurring';
import { useDebts } from '../hooks/useDebts';
import { useFeedback } from '../context/FeedbackContext';
import {
  computeBudgetPlan,
  computeInstallmentPlans,
  computeMonthCloseoutSummary,
  computeUpcomingBillReminders,
  formatPesoCompact,
  isSchemaMissingError,
  listCreditCardStatements,
  toCents,
  todayLocalYmd,
  V2_10_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';
import {
  buildTransactionsCsv,
  buildFullBackupJson,
  validateBackupJson,
} from '../utils/dataSafetyExport';
import { formatCurrency } from '../utils/format';
import {
  LEDGER_START_MONTH,
  LEDGER_START_YEAR,
  clampToLedgerStart,
} from '../utils/ledgerStart';
import versionInfo from '../../version.json';
import CategoryForm from '../components/CategoryForm';
import CategoryIcon from '../components/CategoryIcon';
import MonthSelector from '../components/MonthSelector';
import AiExportModal from '../components/AiExportModal';
import BackupRestoreModal from '../components/BackupRestoreModal';
import CsvImportModal from '../components/CsvImportModal';
import './Settings.css';

function ordinalDay(n) {
  const num = Number(n);
  if (!Number.isInteger(num) || num < 1) return '';
  const mod100 = num % 100;
  if (mod100 >= 11 && mod100 <= 13) return `${num}th`;
  const mod10 = num % 10;
  if (mod10 === 1) return `${num}st`;
  if (mod10 === 2) return `${num}nd`;
  if (mod10 === 3) return `${num}rd`;
  return `${num}th`;
}

function downloadTextFile(content, filename, mimeType) {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}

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
  { name: 'Clothing', icon: 'clothing', sort_order: 12 },
];

const SETTINGS_TABS = [
  { id: 'accounts', label: 'Accounts & Categories' },
  { id: 'reminders', label: 'Reminders' },
  { id: 'backups', label: 'Backups & Export' },
];

const WEB_NOTIF_STORAGE_KEY = 'mt_web_bill_notifications';

// Heavy data hooks live ONLY inside this lazy-mounted child tab
const BackupsExportTab = ({ user, categories, paymentMethods, wallets, templates, showToast }) => {
  const [isExportingCsv, setIsExportingCsv] = useState(false);
  const [isExportingJson, setIsExportingJson] = useState(false);
  const [backupVerification, setBackupVerification] = useState(null);
  const [showRestoreModal, setShowRestoreModal] = useState(false);
  const [showCsvImportModal, setShowCsvImportModal] = useState(false);
  const [csvExistingExpenses, setCsvExistingExpenses] = useState([]);
  const [csvExistingIncome, setCsvExistingIncome] = useState([]);
  const backupFileInputRef = useRef(null);

  const currentDate = new Date();
  const initialExportPeriod = clampToLedgerStart(
    currentDate.getMonth(),
    currentDate.getFullYear(),
  );
  const [exportMonth, setExportMonth] = useState(initialExportPeriod.month);
  const [exportYear, setExportYear] = useState(initialExportPeriod.year);
  const [showAiExport, setShowAiExport] = useState(false);

  const { fetchDashboardData, data: dashboardData, loading: dashLoading } = useDashboard();
  const { expenses: monthExpenses, fetchAllExpenses, insertExpensesBatch } = useExpenses(
    exportMonth,
    exportYear,
  );
  const { income: monthIncome, fetchAllIncome } = useIncome(exportMonth, exportYear);
  const { recurring } = useRecurring();
  const { debts, paymentsByDebt } = useDebts();
  const {
    budgetSettings,
    sinkingFunds,
    variableBillMonths,
    bucketTransfers,
    computePlan,
  } = useBudgetPlan(exportMonth, exportYear);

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

  const exportPrevPlan = useMemo(() => {
    const prevMonth0 = exportMonth === 0 ? 11 : exportMonth - 1;
    const prevYear = exportMonth === 0 ? exportYear - 1 : exportYear;
    const inLedger =
      prevYear > LEDGER_START_YEAR ||
      (prevYear === LEDGER_START_YEAR && prevMonth0 >= LEDGER_START_MONTH);
    if (!inLedger || !dashboardData?.allExpenses || !dashboardData?.allIncome) {
      return null;
    }
    return computeBudgetPlan({
      year: prevYear,
      month: prevMonth0 + 1,
      monthExpenses: dashboardData.allExpenses,
      monthIncome: dashboardData.allIncome,
      allExpenses: dashboardData.allExpenses,
      allIncome: dashboardData.allIncome,
      recurring,
      budgetSettings,
      sinkingFunds,
      variableBillMonths,
      bucketTransfers,
      todayYmd: todayLocalYmd(),
    });
  }, [
    exportMonth,
    exportYear,
    dashboardData?.allExpenses,
    dashboardData?.allIncome,
    recurring,
    budgetSettings,
    sinkingFunds,
    variableBillMonths,
    bucketTransfers,
  ]);

  const exportMonthCloseout = useMemo(() => {
    if (!exportPlan) return null;
    return computeMonthCloseoutSummary({
      plan: exportPlan,
      prevPlan: exportPrevPlan,
      bucketTransfers,
      todayYmd: todayLocalYmd(),
    });
  }, [exportPlan, exportPrevPlan, bucketTransfers]);

  const exportInstallmentPlans = useMemo(
    () =>
      computeInstallmentPlans(
        dashboardData?.allExpenses || monthExpenses || [],
        todayLocalYmd(),
      ),
    [dashboardData?.allExpenses, monthExpenses],
  );

  const exportCreditCardStatements = useMemo(() => {
    const todayYmd = todayLocalYmd();
    const allExp = dashboardData?.allExpenses || monthExpenses || [];
    return (paymentMethods || [])
      .filter(
        (pm) =>
          String(pm?.type || '').toLowerCase() === 'credit' &&
          pm.statement_cutoff_day != null,
      )
      .flatMap((card) =>
        listCreditCardStatements({
          card,
          anchorYear: exportYear,
          anchorMonth: exportMonth + 1,
          expenses: allExp,
          todayYmd,
          monthsBack: 2,
          monthsForward: 1,
        }),
      );
  }, [paymentMethods, dashboardData?.allExpenses, monthExpenses, exportYear, exportMonth]);

  const exportUpcomingReminders = useMemo(
    () =>
      computeUpcomingBillReminders({
        recurring,
        paymentMethods,
        monthExpenses,
        allExpenses: dashboardData?.allExpenses || monthExpenses,
        variableBillMonths,
        todayYmd: todayLocalYmd(),
        leadDays: 14,
        includeFlexible: true,
      }),
    [
      recurring,
      paymentMethods,
      monthExpenses,
      dashboardData?.allExpenses,
      variableBillMonths,
    ],
  );

  const handleExportAllTransactionsCsv = async () => {
    setIsExportingCsv(true);
    try {
      const [expRes, incRes] = await Promise.all([fetchAllExpenses(), fetchAllIncome()]);
      if (expRes?.error || incRes?.error) {
        showToast(expRes?.error || incRes?.error || 'Failed to load transactions.', 'error');
        return;
      }
      const csv = buildTransactionsCsv({
        expenses: expRes?.data || [],
        income: incRes?.data || [],
        categories,
        paymentMethods,
        wallets,
      });
      const today = todayLocalYmd();
      downloadTextFile(
        '\uFEFF' + csv,
        `money-tracker-transactions-${today}.csv`,
        'text/csv;charset=utf-8;',
      );
      showToast(
        `Exported ${(expRes?.data || []).length + (incRes?.data || []).length} transactions to CSV`,
        'success',
      );
    } finally {
      setIsExportingCsv(false);
    }
  };

  const handleDownloadFullJsonBackup = async () => {
    setIsExportingJson(true);
    try {
      const [expRes, incRes] = await Promise.all([fetchAllExpenses(), fetchAllIncome()]);
      if (expRes?.error || incRes?.error) {
        showToast(expRes?.error || incRes?.error || 'Failed to fetch full ledger data.', 'error');
        return;
      }

      let categoryKeywordStats = [];
      if (user?.id) {
        try {
          const statsRes = await supabase
            .from('category_keyword_stats')
            .select('*')
            .eq('user_id', user.id);
          if (!statsRes.error && Array.isArray(statsRes.data)) {
            categoryKeywordStats = statsRes.data;
          } else if (statsRes.error && !isSchemaMissingError(statsRes.error)) {
            categoryKeywordStats = [];
          }
        } catch {
          categoryKeywordStats = [];
        }
      }

      const jsonStr = buildFullBackupJson({
        exportedAt: new Date().toISOString(),
        appVersion: versionInfo.version,
        wallets,
        categories,
        paymentMethods,
        expenses: expRes?.data || [],
        income: incRes?.data || [],
        recurring,
        budgetSettings,
        sinkingFunds,
        variableBillMonths,
        bucketTransfers,
        debts,
        debtPayments: Object.values(paymentsByDebt || {}).flat(),
        categoryKeywordStats,
        expenseTemplates: templates || [],
      });
      const today = todayLocalYmd();
      downloadTextFile(
        jsonStr,
        `money-tracker-backup-${today}.json`,
        'application/json;charset=utf-8;',
      );
      showToast('Full JSON backup downloaded', 'success');
    } finally {
      setIsExportingJson(false);
    }
  };

  const handleVerifyBackupFileChange = async (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;

    try {
      const rawText = await file.text();
      const result = validateBackupJson(rawText);
      setBackupVerification({
        fileName: file.name,
        result,
      });
      if (result.valid) {
        showToast(
          `Backup verified: ${result.summary?.totalRecords ?? 0} total records`,
          'success',
        );
      } else {
        showToast('Backup verification found errors', 'error');
      }
    } catch (err) {
      showToast(`Could not read backup file: ${err.message}`, 'error');
    }
  };

  const handleOpenCsvImport = async () => {
    const [expRes, incRes] = await Promise.all([fetchAllExpenses(), fetchAllIncome()]);
    setCsvExistingExpenses(expRes?.data || []);
    setCsvExistingIncome(incRes?.data || []);
    setShowCsvImportModal(true);
  };

  const handleImportIncomeBatch = async (incomePayloads) => {
    if (!user?.id || !Array.isArray(incomePayloads) || incomePayloads.length === 0) {
      return { insertedCount: 0, error: null };
    }
    const rows = incomePayloads.map((row) => ({ ...row, user_id: user.id }));
    let insertedCount = 0;
    const errors = [];
    for (let i = 0; i < rows.length; i += 100) {
      const chunk = rows.slice(i, i + 100);
      const { data: inserted, error: err } = await supabase
        .from('income')
        .insert(chunk)
        .select('id');
      if (err) errors.push(err.message || 'Income insert failed.');
      else insertedCount += (inserted || chunk).length;
    }
    return {
      insertedCount,
      error: errors.length > 0 ? errors.join(' ') : null,
    };
  };

  return (
    <div className="set-grid">
      <section
        className="set-section set-section--full"
        aria-labelledby="settings-data-safety-heading"
      >
        <div className="set-section-head">
          <div className="set-section-title">
            <span className="set-section-icon set-section-icon--emerald" aria-hidden="true">
              <ShieldCheck size={17} />
            </span>
            <h2 id="settings-data-safety-heading">Data Safety &amp; Backups</h2>
          </div>
        </div>

        <div className="set-card set-backup-card">
          <div className="set-ai-export-body">
            <div className="set-ai-export-copy">
              <h3>Export, Verify, Restore &amp; Import</h3>
              <p>
                Download CSV/JSON snapshots, verify backup files, restore safely with Merge or
                Replace All, or import bank/GCash CSV statements with automatic duplicate detection.
              </p>
            </div>

            <div className="set-backup-actions">
              <button
                type="button"
                className="set-secondary-btn"
                onClick={handleExportAllTransactionsCsv}
                disabled={isExportingCsv}
              >
                <Download size={15} aria-hidden="true" />
                <span>{isExportingCsv ? 'Exporting CSV...' : 'Export CSV'}</span>
              </button>

              <button
                type="button"
                className="set-primary-btn"
                onClick={handleDownloadFullJsonBackup}
                disabled={isExportingJson}
              >
                <FileJson size={15} aria-hidden="true" />
                <span>{isExportingJson ? 'Preparing Backup...' : 'Full JSON Backup'}</span>
              </button>

              <button
                type="button"
                className="set-secondary-btn"
                onClick={() => backupFileInputRef.current?.click()}
              >
                <ShieldCheck size={15} aria-hidden="true" />
                <span>Verify Backup</span>
              </button>
              <input
                ref={backupFileInputRef}
                type="file"
                accept=".json,application/json"
                className="sr-only"
                onChange={handleVerifyBackupFileChange}
                aria-label="Select JSON backup file to verify"
              />

              <button
                type="button"
                className="set-secondary-btn"
                onClick={() => setShowRestoreModal(true)}
              >
                <DatabaseBackup size={15} aria-hidden="true" />
                <span>Restore Backup</span>
              </button>

              <button
                type="button"
                className="set-secondary-btn"
                onClick={handleOpenCsvImport}
              >
                <FileSpreadsheet size={15} aria-hidden="true" />
                <span>Import Bank / GCash CSV</span>
              </button>
            </div>
          </div>

          {backupVerification && (
            <div
              className={`set-verify-result ${
                backupVerification.result.valid ? 'is-valid' : 'is-invalid'
              }`}
              role="status"
            >
              <div className="set-verify-head">
                <div className="set-verify-title-wrap">
                  {backupVerification.result.valid ? (
                    <CheckCircle2 size={17} className="is-valid-icon" aria-hidden="true" />
                  ) : (
                    <AlertTriangle size={17} className="is-invalid-icon" aria-hidden="true" />
                  )}
                  <div>
                    <strong>
                      {backupVerification.fileName}:{' '}
                      {backupVerification.result.valid
                        ? 'Backup Integrity Verified'
                        : 'Backup Validation Failed'}
                    </strong>
                    {backupVerification.result.summary && (
                      <p className="set-verify-meta">
                        Schema v{backupVerification.result.summary.schemaVersion || '?'} · App v
                        {backupVerification.result.summary.appVersion || '?'} ·{' '}
                        {backupVerification.result.summary.totalRecords} total records
                        {backupVerification.result.summary.hasBudgetSettings
                          ? ' · Budget settings included'
                          : ''}
                      </p>
                    )}
                  </div>
                </div>
                <button
                  type="button"
                  className="set-icon-btn"
                  onClick={() => setBackupVerification(null)}
                  aria-label="Dismiss verification result"
                >
                  <X size={15} />
                </button>
              </div>

              {backupVerification.result.summary?.counts && (
                <div className="set-verify-counts">
                  {Object.entries(backupVerification.result.summary.counts).map(
                    ([tableKey, count]) => (
                      <span key={tableKey} className="set-verify-count-pill tabular-nums">
                        {tableKey}: <strong>{count}</strong>
                      </span>
                    ),
                  )}
                </div>
              )}

              {backupVerification.result.errors.length > 0 && (
                <ul className="set-verify-list is-errors">
                  {backupVerification.result.errors.map((errMsg, idx) => (
                    <li key={idx}>{errMsg}</li>
                  ))}
                </ul>
              )}

              {backupVerification.result.warnings.length > 0 && (
                <ul className="set-verify-list is-warnings">
                  {backupVerification.result.warnings.map((warnMsg, idx) => (
                    <li key={idx}>{warnMsg}</li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </div>
      </section>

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
              <h3>Complete Financial Snapshot</h3>
              <p>
                Export all Dashboard KPIs, 6-month trends, category averages, recurring expenses &amp;
                subscriptions, budget waterfall, credit card statements, installments, sinking funds,
                and full transaction history for any AI (ChatGPT, Claude, Gemini).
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

      <BackupRestoreModal
        isOpen={showRestoreModal}
        onClose={() => setShowRestoreModal(false)}
        userId={user?.id}
        onRestoreComplete={(res) => {
          if (res?.ok) showToast('Backup restored successfully', 'success');
          else showToast('Restore finished with some errors', 'warning');
        }}
      />

      <CsvImportModal
        isOpen={showCsvImportModal}
        onClose={() => setShowCsvImportModal(false)}
        categories={categories}
        paymentMethods={paymentMethods}
        wallets={wallets}
        existingExpenses={csvExistingExpenses}
        existingIncome={csvExistingIncome}
        insertExpensesBatch={insertExpensesBatch}
        importIncomeBatch={handleImportIncomeBatch}
        onImportComplete={({ expensesInserted, incomeInserted, errors }) => {
          if (errors?.length > 0) {
            showToast('CSV import completed with errors', 'warning');
          } else {
            showToast(
              `Imported ${expensesInserted} expense(s) and ${incomeInserted} income row(s)`,
              'success',
            );
          }
        }}
      />

      <AiExportModal
        isOpen={showAiExport}
        onClose={() => setShowAiExport(false)}
        periodLabel={exportPeriodLabel}
        year={exportYear}
        month={exportMonth + 1}
        plan={exportPlan}
        prevPlan={exportPrevPlan}
        budgetSettings={budgetSettings}
        cashOnHand={dashboardData?.cashOnHand}
        dashboardData={dashboardData}
        recurring={recurring}
        sinkingFunds={sinkingFunds}
        monthExpenses={monthExpenses}
        monthIncome={monthIncome}
        allExpenses={dashboardData?.allExpenses}
        allIncome={dashboardData?.allIncome}
        categories={categories}
        wallets={wallets}
        paymentMethods={paymentMethods}
        variableBillMonths={variableBillMonths}
        bucketTransfers={bucketTransfers}
        creditCardStatements={exportCreditCardStatements}
        installmentPlans={exportInstallmentPlans}
        monthCloseout={exportMonthCloseout}
        upcomingReminders={exportUpcomingReminders}
      />
    </div>
  );
};

const Settings = () => {
  const { user } = useAuth();
  const {
    categories,
    addCategory,
    updateCategory,
    deleteCategory,
    getCategoryUsageCount,
    mergeCategory,
  } = useCategories();
  const {
    paymentMethods,
    addPaymentMethod,
    updatePaymentMethod,
    deletePaymentMethod,
    updatePaymentMethodOrder,
    getPaymentMethodUsageCount,
  } = usePaymentMethods();
  const { wallets } = useWallets();
  const {
    templates,
    createTemplate,
    updateTemplate,
    deleteTemplate,
    migrationMissing: templatesMigrationMissing,
  } = useExpenseTemplates();
  const { showToast, confirm } = useFeedback();

  const [activeTab, setActiveTab] = useState('accounts');

  const [showCategoryForm, setShowCategoryForm] = useState(false);
  const [editingCategory, setEditingCategory] = useState(null);
  const [mergingCategory, setMergingCategory] = useState(null);
  const [mergeTargetId, setMergeTargetId] = useState('');
  const [isMerging, setIsMerging] = useState(false);
  const [isSeeding, setIsSeeding] = useState(false);

  // Lightweight auto_sort_categories flag without mounting heavy useBudgetPlan
  const [autoSortCategoriesEnabled, setAutoSortCategoriesEnabled] = useState(true);
  const [savingAutoSort, setSavingAutoSort] = useState(false);

  useEffect(() => {
    if (!user?.id) return;
    let active = true;
    supabase
      .from('budget_settings')
      .select('auto_sort_categories')
      .eq('user_id', user.id)
      .maybeSingle()
      .then(({ data, error }) => {
        if (!active || error || !data) return;
        setAutoSortCategoriesEnabled(data.auto_sort_categories !== false);
      });
    return () => {
      active = false;
    };
  }, [user?.id]);

  // Billing cycle inline editor state
  const [editingBillingPmId, setEditingBillingPmId] = useState(null);
  const [billingCutoffDay, setBillingCutoffDay] = useState('');
  const [billingDueMode, setBillingDueMode] = useState('days');
  const [billingDueDays, setBillingDueDays] = useState('25');
  const [billingFixedDueDay, setBillingFixedDueDay] = useState('');
  const [savingBillingPmId, setSavingBillingPmId] = useState(null);

  // Quick Expense Templates Manager state
  const [editingTemplateId, setEditingTemplateId] = useState(null);
  const [tplName, setTplName] = useState('');
  const [tplAmount, setTplAmount] = useState('');
  const [tplDesc, setTplDesc] = useState('');
  const [tplCatId, setTplCatId] = useState('');
  const [tplPmId, setTplPmId] = useState('');
  const [tplClass, setTplClass] = useState('non_essential');
  const [savingTemplate, setSavingTemplate] = useState(false);

  // Web Bill Reminder Notifications state
  const notificationsSupported =
    typeof window !== 'undefined' && typeof window.Notification !== 'undefined';
  const [notifPermission, setNotifPermission] = useState(() =>
    notificationsSupported ? window.Notification.permission : 'unsupported',
  );
  const [webBillNotifsEnabled, setWebBillNotifsEnabled] = useState(() => {
    try {
      return window.localStorage.getItem(WEB_NOTIF_STORAGE_KEY) === 'true';
    } catch {
      return false;
    }
  });
  const [togglingNotifs, setTogglingNotifs] = useState(false);

  // Drag and Drop state
  const [draggedIdx, setDraggedIdx] = useState(null);
  const [dragOverIdx, setDragOverIdx] = useState(null);

  // Payment Method state
  const [pmType, setPmType] = useState('credit');
  const [pmDetails, setPmDetails] = useState('');
  const [pmBank, setPmBank] = useState('');
  const [pmNetwork, setPmNetwork] = useState('Visa');

  const categoryMap = useMemo(() => {
    const m = new Map();
    categories.forEach((c) => m.set(c.id, c));
    return m;
  }, [categories]);

  const pmMap = useMemo(() => {
    const m = new Map();
    paymentMethods.forEach((p) => m.set(p.id, p));
    return m;
  }, [paymentMethods]);

  const handleAddPaymentMethod = async (e) => {
    if (e) e.preventDefault();
    const trimmedDetails = pmDetails.trim();
    if (!trimmedDetails) {
      showToast(
        pmType === 'credit'
          ? 'Enter the card last 4 digits'
          : 'Enter a bank or app name',
        'warning',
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
    const usage = await getPaymentMethodUsageCount(pm.id);
    const usageNote =
      !usage?.error && usage?.totalCount > 0
        ? `Used in ${usage.expensesCount} expense${usage.expensesCount === 1 ? '' : 's'} and ${usage.recurringCount} recurring rule${usage.recurringCount === 1 ? '' : 's'} — deleting will leave them unassigned. `
        : '';

    const confirmed = await confirm({
      title: 'Delete Payment Method',
      message: `${usageNote}Remove "${pm.label}" from your payment methods?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    const res = await deletePaymentMethod(pm.id);
    if (res?.error) {
      showToast(`Failed to delete payment method: ${res.error}`, 'error');
    } else {
      showToast('Payment method deleted', 'success');
    }
  };

  const handleOpenBillingEditor = (pm) => {
    if (editingBillingPmId === pm.id) {
      setEditingBillingPmId(null);
      return;
    }
    setEditingBillingPmId(pm.id);
    setBillingCutoffDay(pm.statement_cutoff_day != null ? String(pm.statement_cutoff_day) : '');
    if (pm.payment_due_day != null && pm.due_days_after_cutoff == null) {
      setBillingDueMode('fixed');
      setBillingFixedDueDay(String(pm.payment_due_day));
      setBillingDueDays('25');
    } else {
      setBillingDueMode('days');
      setBillingDueDays(pm.due_days_after_cutoff != null ? String(pm.due_days_after_cutoff) : '25');
      setBillingFixedDueDay(pm.payment_due_day != null ? String(pm.payment_due_day) : '');
    }
  };

  const billingPreviewText = useMemo(() => {
    const cutoff = Number(billingCutoffDay);
    if (!billingCutoffDay || !Number.isInteger(cutoff) || cutoff < 1 || cutoff > 31) {
      return 'Set a cut-off day (1–31) to track statement cycles.';
    }
    if (billingDueMode === 'days') {
      const days = Number(billingDueDays);
      if (billingDueDays && Number.isInteger(days) && days >= 1 && days <= 60) {
        return `Cut-off ${ordinalDay(cutoff)} -> Due ~${days} day${days === 1 ? '' : 's'} after cut-off`;
      }
      return `Cut-off ${ordinalDay(cutoff)} -> Enter 1–60 days after cut-off`;
    }
    const fixed = Number(billingFixedDueDay);
    if (billingFixedDueDay && Number.isInteger(fixed) && fixed >= 1 && fixed <= 31) {
      const timing = fixed > cutoff ? 'same month' : 'following month';
      return `Cut-off ${ordinalDay(cutoff)} -> Due ${ordinalDay(fixed)} (${timing})`;
    }
    return `Cut-off ${ordinalDay(cutoff)} -> Enter fixed due day (1–31)`;
  }, [billingCutoffDay, billingDueMode, billingDueDays, billingFixedDueDay]);

  const handleSaveBillingCycle = async (e, pm) => {
    e.preventDefault();
    const rawCutoff = billingCutoffDay.trim();
    let cutoffValue = null;
    if (rawCutoff !== '') {
      cutoffValue = Number(rawCutoff);
      if (!Number.isInteger(cutoffValue) || cutoffValue < 1 || cutoffValue > 31) {
        showToast('Statement cut-off day must be between 1 and 31.', 'warning');
        return;
      }
    }

    let dueDaysValue = null;
    let fixedDueValue = null;

    if (cutoffValue !== null) {
      if (billingDueMode === 'days') {
        const rawDays = billingDueDays.trim();
        if (rawDays !== '') {
          dueDaysValue = Number(rawDays);
          if (!Number.isInteger(dueDaysValue) || dueDaysValue < 1 || dueDaysValue > 60) {
            showToast('Days after cut-off must be between 1 and 60.', 'warning');
            return;
          }
        }
      } else {
        const rawFixed = billingFixedDueDay.trim();
        if (rawFixed !== '') {
          fixedDueValue = Number(rawFixed);
          if (!Number.isInteger(fixedDueValue) || fixedDueValue < 1 || fixedDueValue > 31) {
            showToast('Fixed due day must be between 1 and 31.', 'warning');
            return;
          }
        }
      }
    }

    setSavingBillingPmId(pm.id);
    try {
      const res = await updatePaymentMethod(pm.id, {
        statement_cutoff_day: cutoffValue,
        due_days_after_cutoff: dueDaysValue,
        payment_due_day: fixedDueValue,
      });
      if (res?.error) {
        showToast(res.error, 'error');
        return;
      }
      showToast(`Billing cycle updated for ${pm.label}`, 'success');
      setEditingBillingPmId(null);
    } finally {
      setSavingBillingPmId(null);
    }
  };

  const handleDeleteCategory = async (cat) => {
    if (cat.is_default) return;
    const usage = await getCategoryUsageCount(cat.id);
    const usageNote =
      !usage?.error && usage?.totalCount > 0
        ? `Used in ${usage.expensesCount} expense${usage.expensesCount === 1 ? '' : 's'} and ${usage.recurringCount} recurring rule${usage.recurringCount === 1 ? '' : 's'} — deleting will leave them uncategorized (consider merging first). `
        : '';

    const confirmed = await confirm({
      title: 'Delete Category',
      message: `${usageNote}Remove category "${cat.name}"?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    const res = await deleteCategory(cat.id);
    if (res?.error) {
      showToast(`Failed to delete category: ${res.error}`, 'error');
    } else {
      showToast(`Category "${cat.name}" deleted`, 'success');
    }
  };

  const handleOpenMergeModal = (cat) => {
    const firstTarget = categories.find((c) => c.id !== cat.id);
    setMergingCategory(cat);
    setMergeTargetId(firstTarget?.id || '');
  };

  const handleConfirmMerge = async (e) => {
    e.preventDefault();
    if (!mergingCategory || !mergeTargetId) return;
    setIsMerging(true);
    try {
      const res = await mergeCategory(mergingCategory.id, mergeTargetId);
      if (res?.error) {
        showToast(res.error, 'error');
        return;
      }
      const targetName =
        categories.find((c) => c.id === mergeTargetId)?.name || 'target category';
      showToast(
        `Merged "${mergingCategory.name}" into "${targetName}" (${res.data?.moved_expenses ?? 0} expenses, ${res.data?.moved_recurring ?? 0} recurring rules moved)`,
        'success',
      );
      setMergingCategory(null);
      setMergeTargetId('');
    } finally {
      setIsMerging(false);
    }
  };

  const handleSeedCategories = async () => {
    if (isSeeding) return;
    setIsSeeding(true);
    try {
      const categoryCounts = {};
      for (const c of categories) {
        const lowerName = c.name.toLowerCase();
        if (!categoryCounts[lowerName]) categoryCounts[lowerName] = [];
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

  const handleDragStart = (e, index) => {
    setDraggedIdx(index);
    e.dataTransfer.effectAllowed = 'move';
  };

  const handleDragOver = (e, index) => {
    e.preventDefault();
    if (dragOverIdx !== index) setDragOverIdx(index);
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

  const handleToggleAutoSortCategories = async () => {
    if (savingAutoSort || !user?.id) return;
    const next = !autoSortCategoriesEnabled;
    setSavingAutoSort(true);
    try {
      const { error: err } = await supabase
        .from('budget_settings')
        .upsert(
          { user_id: user.id, auto_sort_categories: next },
          { onConflict: 'user_id' },
        );
      if (err) {
        showToast(err.message || 'Failed to save preference', 'error');
      } else {
        setAutoSortCategoriesEnabled(next);
        showToast(
          next
            ? 'Smart category auto-sorting enabled'
            : 'Smart category auto-sorting disabled',
          'success',
        );
      }
    } finally {
      setSavingAutoSort(false);
    }
  };

  const handleToggleWebBillNotifs = async () => {
    if (togglingNotifs) return;
    const next = !webBillNotifsEnabled;

    if (!next) {
      setWebBillNotifsEnabled(false);
      try {
        window.localStorage.setItem(WEB_NOTIF_STORAGE_KEY, 'false');
      } catch {
        // Ignore storage errors
      }
      showToast('Web bill reminder notifications turned off', 'info');
      return;
    }

    if (!notificationsSupported) {
      showToast('This browser does not support desktop notifications.', 'warning');
      return;
    }

    setTogglingNotifs(true);
    try {
      let currentPerm = window.Notification.permission;
      if (currentPerm === 'default' && typeof window.Notification.requestPermission === 'function') {
        currentPerm = await window.Notification.requestPermission();
      }
      setNotifPermission(currentPerm);

      if (currentPerm === 'granted') {
        setWebBillNotifsEnabled(true);
        try {
          window.localStorage.setItem(WEB_NOTIF_STORAGE_KEY, 'true');
        } catch {
          // Ignore storage errors
        }
        showToast('Web bill reminder notifications enabled', 'success');
      } else if (currentPerm === 'denied') {
        setWebBillNotifsEnabled(false);
        try {
          window.localStorage.setItem(WEB_NOTIF_STORAGE_KEY, 'false');
        } catch {
          // Ignore storage errors
        }
        showToast(
          'Notifications are blocked in your browser settings. Allow notifications for this site to enable alerts.',
          'warning',
        );
      } else {
        setWebBillNotifsEnabled(false);
        showToast('Notification permission was not granted.', 'info');
      }
    } finally {
      setTogglingNotifs(false);
    }
  };

  const resetTemplateForm = () => {
    setEditingTemplateId(null);
    setTplName('');
    setTplAmount('');
    setTplDesc('');
    setTplCatId('');
    setTplPmId('');
    setTplClass('non_essential');
  };

  const handleEditTemplate = (tpl) => {
    setEditingTemplateId(tpl.id);
    setTplName(tpl.name || '');
    setTplAmount(tpl.amount !== undefined && tpl.amount !== null ? String(tpl.amount) : '');
    setTplDesc(tpl.description || '');
    setTplCatId(tpl.category_id || '');
    setTplPmId(tpl.payment_method_id || '');
    setTplClass(tpl.expense_class === 'essential' ? 'essential' : 'non_essential');
  };

  const handleSaveTemplate = async (e) => {
    e.preventDefault();
    if (savingTemplate) return;
    const trimmedName = tplName.trim();
    const numericAmt = Number(tplAmount);
    if (!trimmedName) {
      showToast('Template name is required.', 'warning');
      return;
    }
    if (!Number.isFinite(numericAmt) || numericAmt <= 0) {
      showToast('Amount must be greater than zero.', 'warning');
      return;
    }

    setSavingTemplate(true);
    try {
      const payload = {
        name: trimmedName,
        amount: numericAmt,
        description: tplDesc.trim() || null,
        category_id: tplCatId || null,
        payment_method_id: tplPmId || null,
        expense_class: tplClass,
      };
      const res = editingTemplateId
        ? await updateTemplate(editingTemplateId, payload)
        : await createTemplate(payload);
      if (res?.error) {
        showToast(res.error, 'error');
        return;
      }
      showToast(editingTemplateId ? 'Template updated' : 'Template created', 'success');
      resetTemplateForm();
    } finally {
      setSavingTemplate(false);
    }
  };

  const handleDeleteTemplate = async (tpl) => {
    const confirmed = await confirm({
      title: 'Delete Template',
      message: `Remove quick template "${tpl.name}"?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;
    const res = await deleteTemplate(tpl.id);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Template deleted', 'success');
      if (editingTemplateId === tpl.id) resetTemplateForm();
    }
  };

  const webNotifStatusText = !notificationsSupported
    ? 'Not supported in this browser. Upcoming alerts still appear in the topbar bell.'
    : notifPermission === 'denied'
      ? 'Blocked by your browser settings. Re-enable notifications for this site to receive alerts.'
      : webBillNotifsEnabled && notifPermission === 'granted'
        ? 'Active. You will get up to one browser notification per due bill or debt each day.'
        : 'Off. Turn on to allow browser alerts when upcoming bills, credit card statements, or debts are due.';

  return (
    <div className="settings-page">
      <header className="set-header">
        <h1>Settings</h1>
        <div className="set-tabs" role="tablist" aria-label="Settings sections">
          {SETTINGS_TABS.map((tab) => {
            const isActive = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={isActive}
                className={`set-tab-btn ${isActive ? 'is-active' : ''}`}
                onClick={() => setActiveTab(tab.id)}
              >
                {tab.label}
              </button>
            );
          })}
        </div>
      </header>

      {activeTab === 'accounts' && (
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
                  paymentMethods.map((pm, idx) => {
                    const isCredit = String(pm.type || '').toLowerCase() === 'credit';
                    const isEditingBilling = editingBillingPmId === pm.id;
                    const billingBadgeText = isCredit
                      ? pm.statement_cutoff_day != null
                        ? `Cut-off ${ordinalDay(pm.statement_cutoff_day)}${
                            pm.due_days_after_cutoff != null
                              ? ` · Due +${pm.due_days_after_cutoff}d`
                              : pm.payment_due_day != null
                                ? ` · Due ${ordinalDay(pm.payment_due_day)}`
                                : ''
                          }`
                        : 'No billing cycle set'
                      : null;

                    return (
                      <div key={pm.id} className="set-pm-entry">
                        <div
                          className={`set-pm-item ${draggedIdx === idx ? 'is-dragging' : ''} ${
                            dragOverIdx === idx && draggedIdx !== idx ? 'is-drag-over' : ''
                          }`}
                          draggable={!isEditingBilling}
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
                            <div className="set-pm-label-stack">
                              <span className="set-item-name">{pm.label}</span>
                              {billingBadgeText && (
                                <span
                                  className={`set-pm-cycle-pill ${
                                    pm.statement_cutoff_day != null ? 'is-configured' : ''
                                  }`}
                                >
                                  {billingBadgeText}
                                </span>
                              )}
                            </div>
                          </div>

                          <div className="set-pm-actions">
                            {isCredit && (
                              <button
                                type="button"
                                className={`set-cycle-btn ${isEditingBilling ? 'is-active' : ''}`}
                                onClick={() => handleOpenBillingEditor(pm)}
                              >
                                <CalendarClock size={13} aria-hidden="true" />
                                <span>{isEditingBilling ? 'Close' : 'Edit Billing Cycle'}</span>
                              </button>
                            )}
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
                        </div>

                        {isCredit && isEditingBilling && (
                          <form
                            className="set-billing-editor"
                            onSubmit={(e) => handleSaveBillingCycle(e, pm)}
                          >
                            <div className="set-billing-grid">
                              <div className="set-billing-field">
                                <label htmlFor={`cutoff-${pm.id}`}>Cut-off Day (1–31)</label>
                                <input
                                  id={`cutoff-${pm.id}`}
                                  type="number"
                                  min="1"
                                  max="31"
                                  className="set-input"
                                  placeholder="e.g. 8"
                                  value={billingCutoffDay}
                                  onChange={(e) => setBillingCutoffDay(e.target.value)}
                                />
                              </div>

                              <div className="set-billing-field">
                                <label>Due Date Rule</label>
                                <div className="set-billing-mode-tabs" role="group" aria-label="Due date calculation mode">
                                  <button
                                    type="button"
                                    className={`set-billing-tab ${
                                      billingDueMode === 'days' ? 'is-active' : ''
                                    }`}
                                    onClick={() => setBillingDueMode('days')}
                                  >
                                    Days After Cut-off
                                  </button>
                                  <button
                                    type="button"
                                    className={`set-billing-tab ${
                                      billingDueMode === 'fixed' ? 'is-active' : ''
                                    }`}
                                    onClick={() => setBillingDueMode('fixed')}
                                  >
                                    Fixed Day
                                  </button>
                                </div>
                              </div>

                              {billingDueMode === 'days' ? (
                                <div className="set-billing-field">
                                  <label htmlFor={`duedays-${pm.id}`}>Days After Cut-off (1–60)</label>
                                  <input
                                    id={`duedays-${pm.id}`}
                                    type="number"
                                    min="1"
                                    max="60"
                                    className="set-input"
                                    placeholder="e.g. 25"
                                    value={billingDueDays}
                                    onChange={(e) => setBillingDueDays(e.target.value)}
                                  />
                                </div>
                              ) : (
                                <div className="set-billing-field">
                                  <label htmlFor={`fixeddue-${pm.id}`}>Fixed Due Day (1–31)</label>
                                  <input
                                    id={`fixeddue-${pm.id}`}
                                    type="number"
                                    min="1"
                                    max="31"
                                    className="set-input"
                                    placeholder="e.g. 2"
                                    value={billingFixedDueDay}
                                    onChange={(e) => setBillingFixedDueDay(e.target.value)}
                                  />
                                </div>
                              )}
                            </div>

                            <div className="set-billing-footer">
                              <span className="set-billing-preview" role="status">
                                {billingPreviewText}
                              </span>
                              <div className="set-billing-btns">
                                <button
                                  type="button"
                                  className="set-secondary-btn"
                                  onClick={() => setEditingBillingPmId(null)}
                                  disabled={savingBillingPmId === pm.id}
                                >
                                  Cancel
                                </button>
                                <button
                                  type="submit"
                                  className="set-primary-btn"
                                  disabled={savingBillingPmId === pm.id}
                                >
                                  {savingBillingPmId === pm.id ? 'Saving...' : 'Save Cycle'}
                                </button>
                              </div>
                            </div>
                          </form>
                        )}
                      </div>
                    );
                  })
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
                  onClick={() => {
                    setEditingCategory(null);
                    setShowCategoryForm(true);
                  }}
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

            <div className="set-card">
              <div className="set-list-item" style={{ marginBottom: '4px' }}>
                <div className="set-pm-label-stack">
                  <label
                    htmlFor="settings-auto-sort-switch"
                    className="set-item-name"
                    style={{ cursor: 'pointer' }}
                  >
                    Auto-sort categories by usage &amp; description
                  </label>
                  <span className="set-pm-cycle-pill">
                    Prioritizes frequently used categories and matches merchant keywords as you type
                  </span>
                </div>
                <button
                  id="settings-auto-sort-switch"
                  type="button"
                  role="switch"
                  aria-checked={autoSortCategoriesEnabled}
                  disabled={savingAutoSort}
                  onClick={handleToggleAutoSortCategories}
                  className={`set-toggle-switch ${autoSortCategoriesEnabled ? 'is-on' : ''}`}
                >
                  <span className="set-toggle-thumb" />
                </button>
              </div>

              <div className="set-categories-grid">
                {categories.map((cat, idx) => {
                  const hasCap = Number(cat.monthly_cap) > 0;
                  return (
                    <motion.div
                      key={cat.id}
                      className="set-category-chip"
                      initial={{ opacity: 0, scale: 0.96 }}
                      animate={{ opacity: 1, scale: 1 }}
                      transition={{
                        duration: 0.18,
                        delay: Math.min(idx * 0.015, 0.18),
                        ease: [0.16, 1, 0.3, 1],
                      }}
                    >
                      <div className="set-cat-chip-controls">
                        <button
                          type="button"
                          className="set-cat-ctrl-btn"
                          onClick={() => {
                            setEditingCategory(cat);
                            setShowCategoryForm(true);
                          }}
                          aria-label={`Edit category ${cat.name}`}
                          title="Edit name, icon, or monthly cap"
                        >
                          <Pencil size={12} />
                        </button>
                        {categories.length > 1 && (
                          <button
                            type="button"
                            className="set-cat-ctrl-btn"
                            onClick={() => handleOpenMergeModal(cat)}
                            aria-label={`Merge category ${cat.name}`}
                            title="Merge into another category"
                          >
                            <GitMerge size={12} />
                          </button>
                        )}
                        {!cat.is_default && (
                          <button
                            type="button"
                            className="set-cat-ctrl-btn is-delete"
                            onClick={() => handleDeleteCategory(cat)}
                            aria-label={`Delete category ${cat.name}`}
                            title="Delete category"
                          >
                            <Trash2 size={12} />
                          </button>
                        )}
                      </div>
                      <span className="set-cat-emoji-badge" aria-hidden="true">
                        <CategoryIcon categoryName={cat.name} storedIcon={cat.icon} size={15} />
                      </span>
                      <span className="set-cat-name">{cat.name}</span>
                      {hasCap && (
                        <span className="set-cat-cap-pill tabular-nums">
                          Cap {formatPesoCompact(toCents(cat.monthly_cap))}
                        </span>
                      )}
                      {cat.is_default && <span className="set-cat-default-tag">Default</span>}
                    </motion.div>
                  );
                })}
              </div>
            </div>
          </section>
        </div>
      )}

      {activeTab === 'reminders' && (
        <div className="set-grid">
          <section
            className="set-section set-section--full"
            aria-labelledby="settings-web-notif-heading"
          >
            <div className="set-section-head">
              <div className="set-section-title">
                <span className="set-section-icon set-section-icon--emerald" aria-hidden="true">
                  {webBillNotifsEnabled && notifPermission === 'granted' ? (
                    <Bell size={17} />
                  ) : (
                    <BellOff size={17} />
                  )}
                </span>
                <h2 id="settings-web-notif-heading">Bill Reminder Notifications</h2>
              </div>
            </div>

            <div className="set-card">
              <div className="set-list-item">
                <div className="set-pm-label-stack">
                  <label
                    htmlFor="settings-web-bill-notif-switch"
                    className="set-item-name"
                    style={{ cursor: notificationsSupported ? 'pointer' : 'default' }}
                  >
                    Web Bill Reminder Notifications
                  </label>
                  <span className="set-pm-cycle-pill">{webNotifStatusText}</span>
                </div>
                <button
                  id="settings-web-bill-notif-switch"
                  type="button"
                  role="switch"
                  aria-checked={Boolean(webBillNotifsEnabled && notifPermission === 'granted')}
                  disabled={!notificationsSupported || togglingNotifs}
                  onClick={handleToggleWebBillNotifs}
                  className={`set-toggle-switch ${
                    webBillNotifsEnabled && notifPermission === 'granted' ? 'is-on' : ''
                  }`}
                >
                  <span className="set-toggle-thumb" />
                </button>
              </div>
            </div>
          </section>

          {/* TS-1 Quick Expense Templates Manager */}
          <section
            className="set-section set-section--full"
            aria-labelledby="settings-templates-heading"
          >
            <div className="set-section-head">
              <div className="set-section-title">
                <span className="set-section-icon set-section-icon--violet" aria-hidden="true">
                  <Zap size={17} />
                </span>
                <h2 id="settings-templates-heading">Quick Expense Templates</h2>
                <span className="set-count-pill">{templates.length}</span>
              </div>
            </div>

            <div className="set-card">
              {templatesMigrationMissing && (
                <div className="set-verify-result is-invalid" role="status">
                  <div className="set-verify-title-wrap">
                    <AlertTriangle size={16} className="is-invalid-icon" aria-hidden="true" />
                    <span className="set-verify-meta">{V2_10_MIGRATION_REQUIRED_ERROR}</span>
                  </div>
                </div>
              )}

              <div className="set-list">
                {templates.length === 0 ? (
                  <p className="set-empty-note">
                    No templates yet. Save frequent purchases below for 1-tap logging in Expenses.
                  </p>
                ) : (
                  templates.map((tpl) => {
                    const cat = categoryMap.get(tpl.category_id);
                    const pm = pmMap.get(tpl.payment_method_id);
                    return (
                      <div key={tpl.id} className="set-list-item">
                        <div className="set-pm-label-stack">
                          <span className="set-item-name">
                            {tpl.name}{' '}
                            <span className="set-tpl-amt tabular-nums">
                              {formatCurrency(tpl.amount)}
                            </span>
                          </span>
                          <span className="set-pm-cycle-pill">
                            {[
                              cat?.name,
                              pm?.label,
                              tpl.expense_class === 'essential' ? 'Essential' : 'Wants',
                              tpl.description,
                            ]
                              .filter(Boolean)
                              .join(' · ') || 'No defaults'}
                          </span>
                        </div>
                        <div className="set-pm-actions">
                          <button
                            type="button"
                            className="set-icon-btn"
                            onClick={() => handleEditTemplate(tpl)}
                            aria-label={`Edit template ${tpl.name}`}
                            title="Edit template"
                          >
                            <Pencil size={14} />
                          </button>
                          <button
                            type="button"
                            className="set-icon-btn set-icon-btn--delete"
                            onClick={() => handleDeleteTemplate(tpl)}
                            aria-label={`Delete template ${tpl.name}`}
                            title="Delete template"
                          >
                            <Trash2 size={14} />
                          </button>
                        </div>
                      </div>
                    );
                  })
                )}
              </div>

              <form className="set-inline-box" onSubmit={handleSaveTemplate}>
                <div className="set-tpl-form-grid">
                  <input
                    type="text"
                    className="set-input"
                    placeholder="Name (e.g. Morning Coffee)"
                    aria-label="Template name"
                    value={tplName}
                    onChange={(e) => setTplName(e.target.value)}
                    required
                  />
                  <input
                    type="number"
                    min="0.01"
                    step="0.01"
                    className="set-input tabular-nums"
                    placeholder="Amount (₱)"
                    aria-label="Template amount"
                    value={tplAmount}
                    onChange={(e) => setTplAmount(e.target.value)}
                    required
                  />
                  <input
                    type="text"
                    className="set-input"
                    placeholder="Description (optional)"
                    aria-label="Template description"
                    value={tplDesc}
                    onChange={(e) => setTplDesc(e.target.value)}
                  />
                  <select
                    className="set-select"
                    aria-label="Template category"
                    value={tplCatId}
                    onChange={(e) => setTplCatId(e.target.value)}
                  >
                    <option value="">Category (optional)</option>
                    {categories.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.name}
                      </option>
                    ))}
                  </select>
                  <select
                    className="set-select"
                    aria-label="Template payment method"
                    value={tplPmId}
                    onChange={(e) => setTplPmId(e.target.value)}
                  >
                    <option value="">Payment method (optional)</option>
                    {paymentMethods.map((pm) => (
                      <option key={pm.id} value={pm.id}>
                        {pm.label}
                      </option>
                    ))}
                  </select>
                  <select
                    className="set-select"
                    aria-label="Template classification"
                    value={tplClass}
                    onChange={(e) => setTplClass(e.target.value)}
                  >
                    <option value="non_essential">Wants</option>
                    <option value="essential">Essential</option>
                  </select>
                </div>

                <div className="set-tpl-form-actions">
                  {editingTemplateId && (
                    <button
                      type="button"
                      className="set-secondary-btn"
                      onClick={resetTemplateForm}
                    >
                      Cancel Edit
                    </button>
                  )}
                  <button
                    type="submit"
                    className="set-primary-btn"
                    disabled={savingTemplate}
                  >
                    <Plus size={14} aria-hidden="true" />
                    <span>
                      {savingTemplate
                        ? 'Saving...'
                        : editingTemplateId
                          ? 'Update Template'
                          : 'Add Template'}
                    </span>
                  </button>
                </div>
              </form>
            </div>
          </section>
        </div>
      )}

      {activeTab === 'backups' && (
        <BackupsExportTab
          user={user}
          categories={categories}
          paymentMethods={paymentMethods}
          wallets={wallets}
          templates={templates}
          showToast={showToast}
        />
      )}

      <CategoryForm
        isOpen={showCategoryForm}
        initialCategory={editingCategory}
        onClose={() => {
          setShowCategoryForm(false);
          setEditingCategory(null);
        }}
        onSave={async (data) => {
          if (editingCategory) {
            const res = await updateCategory(editingCategory.id, data);
            if (res?.error) {
              showToast(`Failed to update category: ${res.error}`, 'error');
              return;
            }
            showToast(`Category "${data.name}" updated`, 'success');
          } else {
            const res = await addCategory(data);
            if (res?.error) {
              showToast(`Failed to add category: ${res.error}`, 'error');
              return;
            }
            showToast(`Category "${data.name}" added`, 'success');
          }
          setShowCategoryForm(false);
          setEditingCategory(null);
        }}
      />

      <AnimatePresence>
        {mergingCategory && (
          <motion.div
            className="set-merge-backdrop"
            onClick={(e) => {
              if (e.target === e.currentTarget && !isMerging) {
                setMergingCategory(null);
              }
            }}
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.18 }}
          >
            <motion.div
              role="dialog"
              aria-modal="true"
              aria-labelledby="set-merge-modal-title"
              className="set-merge-panel"
              initial={{ opacity: 0, y: 12, scale: 0.97 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, y: 10, scale: 0.97 }}
              transition={{ duration: 0.2, ease: [0.16, 1, 0.3, 1] }}
            >
              <div className="set-merge-header">
                <h2 id="set-merge-modal-title">Merge Category</h2>
                <button
                  type="button"
                  className="set-icon-btn"
                  onClick={() => setMergingCategory(null)}
                  disabled={isMerging}
                  aria-label="Close merge dialog"
                >
                  <X size={16} />
                </button>
              </div>

              <form className="set-merge-form" onSubmit={handleConfirmMerge}>
                <p className="set-merge-desc">
                  Move all expenses and recurring rules from{' '}
                  <strong>{mergingCategory.name}</strong> into another category, then remove{' '}
                  <strong>{mergingCategory.name}</strong>.
                </p>

                <div className="set-billing-field">
                  <label htmlFor="merge-target-select">Merge into...</label>
                  <select
                    id="merge-target-select"
                    className="set-select"
                    value={mergeTargetId}
                    onChange={(e) => setMergeTargetId(e.target.value)}
                    required
                  >
                    <option value="" disabled>
                      Select target category
                    </option>
                    {categories
                      .filter((c) => c.id !== mergingCategory.id)
                      .map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.name}
                        </option>
                      ))}
                  </select>
                </div>

                <div className="set-merge-actions">
                  <button
                    type="button"
                    className="set-secondary-btn"
                    onClick={() => setMergingCategory(null)}
                    disabled={isMerging}
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    className="set-primary-btn"
                    disabled={isMerging || !mergeTargetId}
                  >
                    <GitMerge size={14} aria-hidden="true" />
                    <span>{isMerging ? 'Merging...' : 'Merge Categories'}</span>
                  </button>
                </div>
              </form>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};

export default Settings;
