import React, { useState, useEffect, useId, useRef } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  Upload,
  ShieldCheck,
  AlertTriangle,
  CheckCircle2,
  DatabaseBackup,
  RotateCcw,
} from 'lucide-react';
import { validateBackupJson } from '../utils/dataSafetyExport';
import { executeBackupRestore } from '../utils/backupRestore';
import './BackupRestoreModal.css';

const TABLE_LABELS = {
  wallets: 'Wallets',
  categories: 'Categories',
  payment_methods: 'Payment Methods',
  budget_settings: 'Budget Settings',
  sinking_funds: 'Sinking Funds',
  recurring_transactions: 'Recurring Rules',
  variable_bill_months: 'Variable Bill Months',
  expenses: 'Expenses',
  income: 'Income',
  bucket_transfers: 'Bucket Transfers',
  debts: 'Debts',
  debt_payments: 'Debt Payments',
  category_keyword_stats: 'Keyword Stats',
  expense_templates: 'Quick Templates',
};

const BackupRestoreModal = ({ isOpen, onClose, userId, onRestoreComplete }) => {
  const uid = useId();
  const titleId = `backup-restore-title-${uid}`;
  const fileInputRef = useRef(null);

  const [fileName, setFileName] = useState('');
  const [validation, setValidation] = useState(null);
  const [mode, setMode] = useState('merge'); // 'merge' | 'replace'
  const [confirmText, setConfirmText] = useState('');
  const [isRestoring, setIsRestoring] = useState(false);
  const [progress, setProgress] = useState(null);
  const [result, setResult] = useState(null);
  const [readError, setReadError] = useState('');

  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && !isRestoring) {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose, isRestoring]);

  useEffect(() => {
    if (!isOpen) {
      setFileName('');
      setValidation(null);
      setMode('merge');
      setConfirmText('');
      setIsRestoring(false);
      setProgress(null);
      setResult(null);
      setReadError('');
    }
  }, [isOpen]);

  const processFile = async (file) => {
    if (!file) return;
    setReadError('');
    setResult(null);
    setProgress(null);
    try {
      const rawText = await file.text();
      const validated = validateBackupJson(rawText);
      setFileName(file.name);
      setValidation(validated);
      setConfirmText('');
    } catch (err) {
      setReadError(err?.message || 'Unable to read backup file.');
      setValidation(null);
      setFileName('');
    }
  };

  const handleFileChange = (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    processFile(file);
  };

  const handleDrop = (e) => {
    e.preventDefault();
    if (isRestoring) return;
    const file = e.dataTransfer?.files?.[0];
    processFile(file);
  };

  const replaceUnlocked = mode !== 'replace' || confirmText.trim() === 'RESTORE';
  const canExecute = Boolean(
    validation?.valid && validation?.parsed && userId && !isRestoring && replaceUnlocked,
  );

  const handleRestore = async () => {
    if (!canExecute) return;
    setIsRestoring(true);
    setResult(null);
    setProgress({ table: 'Preparing...', step: 0, total: 14, inserted: 0 });
    try {
      const res = await executeBackupRestore({
        parsedBackup: validation.parsed,
        mode,
        userId,
        onProgress: (p) => setProgress(p),
      });
      setResult(res);
      window.dispatchEvent(new Event('moneytracker:refresh-data'));
      onRestoreComplete?.(res);
    } catch (err) {
      setResult({
        ok: false,
        insertedCounts: {},
        skippedCounts: {},
        errors: [err?.message || 'Restore failed unexpectedly.'],
      });
    } finally {
      setIsRestoring(false);
    }
  };

  const totalInserted = result
    ? Object.values(result.insertedCounts || {}).reduce((sum, n) => sum + Number(n || 0), 0)
    : 0;
  const totalSkipped = result
    ? Object.values(result.skippedCounts || {}).reduce((sum, n) => sum + Number(n || 0), 0)
    : 0;

  const progressPct =
    progress && progress.total > 0
      ? Math.min(100, Math.round((progress.step / progress.total) * 100))
      : 0;

  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          className="br-backdrop"
          onClick={(e) => {
            if (e.target === e.currentTarget && !isRestoring) onClose();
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
            className="br-panel"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="br-header">
              <div className="br-title-wrap">
                <span className="br-header-icon" aria-hidden="true">
                  <DatabaseBackup size={18} />
                </span>
                <div>
                  <h2 id={titleId}>Restore JSON Backup</h2>
                  <p className="br-subtitle">
                    Validate a snapshot and merge safely or replace all account records.
                  </p>
                </div>
              </div>
              <button
                type="button"
                className="br-close-btn"
                onClick={onClose}
                disabled={isRestoring}
                aria-label="Close backup restore dialog"
              >
                <X size={18} aria-hidden="true" />
              </button>
            </div>

            <div className="br-body">
              <div
                className={`br-dropzone ${validation?.valid ? 'is-loaded' : ''}`}
                onDragOver={(e) => e.preventDefault()}
                onDrop={handleDrop}
              >
                <Upload size={22} className="br-dropzone-icon" aria-hidden="true" />
                <div className="br-dropzone-copy">
                  <strong>{fileName || 'Select a Money Tracker JSON backup'}</strong>
                  <span>Drag &amp; drop a `.json` snapshot here or browse files</span>
                </div>
                <button
                  type="button"
                  className="br-btn-secondary"
                  disabled={isRestoring}
                  onClick={() => fileInputRef.current?.click()}
                >
                  {fileName ? 'Choose Different File' : 'Browse JSON File'}
                </button>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".json,application/json"
                  className="sr-only"
                  onChange={handleFileChange}
                  aria-label="Select JSON backup file to restore"
                />
              </div>

              {readError && (
                <div className="br-alert is-error" role="alert">
                  <AlertTriangle size={16} aria-hidden="true" />
                  <span>{readError}</span>
                </div>
              )}

              {validation && !validation.valid && (
                <div className="br-alert is-error" role="alert">
                  <AlertTriangle size={16} aria-hidden="true" />
                  <div>
                    <strong>Validation failed</strong>
                    <ul>
                      {validation.errors.map((errMsg, idx) => (
                        <li key={idx}>{errMsg}</li>
                      ))}
                    </ul>
                  </div>
                </div>
              )}

              {validation?.valid && validation.summary && (
                <>
                  <div className="br-summary-card">
                    <div className="br-summary-head">
                      <CheckCircle2 size={16} className="br-ok-icon" aria-hidden="true" />
                      <div>
                        <strong>Valid backup ready</strong>
                        <span>
                          Schema v{validation.summary.schemaVersion || '?'} · App v
                          {validation.summary.appVersion || '?'} ·{' '}
                          <span className="tabular-nums">
                            {validation.summary.totalRecords}
                          </span>{' '}
                          total records
                          {validation.summary.hasBudgetSettings ? ' · Includes budget settings' : ''}
                        </span>
                      </div>
                    </div>

                    <div className="br-count-grid">
                      {Object.entries(validation.summary.counts || {}).map(([key, count]) => (
                        <span key={key} className="br-count-pill tabular-nums">
                          <span>{TABLE_LABELS[key] || key}</span>
                          <strong>{count}</strong>
                        </span>
                      ))}
                    </div>

                    {validation.warnings?.length > 0 && (
                      <ul className="br-warning-list">
                        {validation.warnings.map((w, idx) => (
                          <li key={idx}>{w}</li>
                        ))}
                      </ul>
                    )}
                  </div>

                  {!result && (
                    <div className="br-mode-section">
                      <span className="br-section-label">Restore Mode</span>
                      <div className="br-mode-grid" role="radiogroup" aria-label="Backup restore mode">
                        <button
                          type="button"
                          role="radio"
                          aria-checked={mode === 'merge'}
                          disabled={isRestoring}
                          className={`br-mode-card ${mode === 'merge' ? 'is-active is-safe' : ''}`}
                          onClick={() => {
                            setMode('merge');
                            setConfirmText('');
                          }}
                        >
                          <ShieldCheck size={16} aria-hidden="true" />
                          <div>
                            <strong>Merge (Safe Default)</strong>
                            <small>Adds missing records and skips rows whose IDs already exist.</small>
                          </div>
                        </button>

                        <button
                          type="button"
                          role="radio"
                          aria-checked={mode === 'replace'}
                          disabled={isRestoring}
                          className={`br-mode-card ${mode === 'replace' ? 'is-active is-danger' : ''}`}
                          onClick={() => setMode('replace')}
                        >
                          <RotateCcw size={16} aria-hidden="true" />
                          <div>
                            <strong>Replace All</strong>
                            <small>
                              Deletes existing records for your account, then restores this backup.
                            </small>
                          </div>
                        </button>
                      </div>

                      {mode === 'replace' && (
                        <div className="br-confirm-box">
                          <label htmlFor={`restore-confirm-${uid}`}>
                            Type <code>RESTORE</code> to unlock Replace All
                          </label>
                          <input
                            id={`restore-confirm-${uid}`}
                            type="text"
                            className="br-confirm-input"
                            placeholder="RESTORE"
                            value={confirmText}
                            disabled={isRestoring}
                            onChange={(e) => setConfirmText(e.target.value)}
                            autoComplete="off"
                          />
                        </div>
                      )}
                    </div>
                  )}
                </>
              )}

              {progress && isRestoring && (
                <div className="br-progress-box" role="status" aria-live="polite">
                  <div className="br-progress-head">
                    <span>Restoring {TABLE_LABELS[progress.table] || progress.table}...</span>
                    <span className="tabular-nums">
                      {progress.step}/{progress.total} ({progressPct}%)
                    </span>
                  </div>
                  <div className="br-progress-track">
                    <div className="br-progress-fill" style={{ width: `${progressPct}%` }} />
                  </div>
                </div>
              )}

              {result && (
                <div
                  className={`br-result-card ${result.ok ? 'is-ok' : 'is-error'}`}
                  role="status"
                >
                  <div className="br-summary-head">
                    {result.ok ? (
                      <CheckCircle2 size={18} className="br-ok-icon" aria-hidden="true" />
                    ) : (
                      <AlertTriangle size={18} className="br-err-icon" aria-hidden="true" />
                    )}
                    <div>
                      <strong>
                        {result.ok ? 'Restore complete' : 'Restore finished with errors'}
                      </strong>
                      <span className="tabular-nums">
                        {totalInserted} inserted · {totalSkipped} skipped
                      </span>
                    </div>
                  </div>

                  <div className="br-count-grid">
                    {Object.entries(result.insertedCounts || {})
                      .filter(([k, ins]) => ins > 0 || (result.skippedCounts?.[k] || 0) > 0)
                      .map(([k, ins]) => (
                        <span key={k} className="br-count-pill tabular-nums">
                          <span>{TABLE_LABELS[k] || k}</span>
                          <strong>
                            +{ins}
                            {result.skippedCounts?.[k] ? ` (${result.skippedCounts[k]} skip)` : ''}
                          </strong>
                        </span>
                      ))}
                  </div>

                  {result.errors?.length > 0 && (
                    <ul className="br-error-list">
                      {result.errors.map((errMsg, idx) => (
                        <li key={idx}>{errMsg}</li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
            </div>

            <div className="br-footer">
              <button
                type="button"
                className="br-btn-secondary"
                onClick={onClose}
                disabled={isRestoring}
              >
                {result ? 'Done' : 'Cancel'}
              </button>

              {!result && (
                <button
                  type="button"
                  className={`br-btn-primary ${mode === 'replace' ? 'is-danger' : ''}`}
                  disabled={!canExecute}
                  onClick={handleRestore}
                >
                  {isRestoring
                    ? 'Restoring...'
                    : mode === 'replace'
                      ? 'Replace All & Restore'
                      : 'Merge Backup'}
                </button>
              )}
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default BackupRestoreModal;
