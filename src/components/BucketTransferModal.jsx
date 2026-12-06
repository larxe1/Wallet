import React, { useEffect, useId, useMemo, useRef, useState } from 'react';
import { format, subDays } from 'date-fns';
import { ArrowLeftRight, CheckCircle2, Trash2, X } from 'lucide-react';
import { formatCurrency, formatDate } from '../utils/format';
import './BucketTransferModal.css';

const BUCKET_OPTIONS = [
  { id: 'emergency', label: 'Emergency Fund' },
  { id: 'grocery', label: 'Grocery Budget' },
  { id: 'utilities', label: 'Utilities / Bills Budget' },
  { id: 'wants', label: 'Wants Allowance' },
  { id: 'sinking', label: 'Sinking Fund' },
];

export const BUCKET_LABELS = {
  emergency: 'Emergency Fund',
  grocery: 'Grocery Budget',
  utilities: 'Utilities / Bills Budget',
  wants: 'Wants Allowance',
  sinking: 'Sinking Fund',
  monthly_ef_plan: 'Monthly EF Plan',
};

function defaultDateForViewedMonth(year, month1Based) {
  const now = new Date();
  if (!year || !month1Based) {
    return format(now, 'yyyy-MM-dd');
  }
  if (Number(year) === now.getFullYear() && Number(month1Based) === now.getMonth() + 1) {
    return format(now, 'yyyy-MM-dd');
  }
  const mm = String(month1Based).padStart(2, '0');
  return `${year}-${mm}-01`;
}

export default function BucketTransferModal({
  isOpen,
  onClose,
  plan,
  budgetSettings,
  bucketTransfers = [],
  initialFromBucket = 'emergency',
  initialToBucket = 'wants',
  isPrivacyMode = false,
  saving = false,
  onAddBucketTransfer,
  onDeleteBucketTransfer,
}) {
  const uid = useId();
  const titleId = `bt-modal-title-${uid}`;
  const fromId = `bt-from-${uid}`;
  const fromFundId = `bt-from-fund-${uid}`;
  const toId = `bt-to-${uid}`;
  const toFundId = `bt-to-fund-${uid}`;
  const amountId = `bt-amount-${uid}`;
  const dateId = `bt-date-${uid}`;
  const noteId = `bt-note-${uid}`;

  const [fromBucket, setFromBucket] = useState(initialFromBucket || 'emergency');
  const [fromSinkingFundId, setFromSinkingFundId] = useState('');
  const [toBucket, setToBucket] = useState(initialToBucket || 'wants');
  const [toSinkingFundId, setToSinkingFundId] = useState('');
  const [amount, setAmount] = useState('');
  const [transferDate, setTransferDate] = useState(() => format(new Date(), 'yyyy-MM-dd'));
  const [note, setNote] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [statusMsg, setStatusMsg] = useState('');
  const [deletingId, setDeletingId] = useState(null);
  const wasOpenRef = useRef(false);

  const fmt = (val) => formatCurrency(val, { masked: isPrivacyMode });

  const sinkingFundList = useMemo(() => {
    const contributions = Array.isArray(plan?.sinkingFundContributions)
      ? plan.sinkingFundContributions
      : [];
    return contributions.map((c) => ({
      id: c.fund?.id,
      name: c.fund?.name || 'Sinking Fund',
      effectiveSaved: Number(c.effectiveSaved ?? c.fund?.saved_amount ?? 0),
    })).filter((f) => Boolean(f.id));
  }, [plan]);

  const sinkingFundMap = useMemo(() => {
    const map = new Map();
    for (const f of sinkingFundList) {
      map.set(f.id, f);
    }
    return map;
  }, [sinkingFundList]);

  const bucketAvailableMap = useMemo(() => {
    const totalSinkingSaved = sinkingFundList.reduce((sum, f) => sum + f.effectiveSaved, 0);
    return {
      emergency: Number(
        plan?.settledEmergencyBalance ??
          plan?.effectiveEmergencyBalance ??
          budgetSettings?.emergency_current_balance ??
          0,
      ),
      grocery: Number(plan?.groceryRemaining ?? 0),
      utilities: Number(plan?.utilitiesRemaining ?? 0),
      wants: Number(plan?.wantsLeftMonth ?? 0),
      sinking: totalSinkingSaved,
    };
  }, [plan, budgetSettings, sinkingFundList]);

  useEffect(() => {
    if (!isOpen) {
      wasOpenRef.current = false;
      return;
    }
    if (wasOpenRef.current) return;
    wasOpenRef.current = true;

    const nextFrom = BUCKET_OPTIONS.some((b) => b.id === initialFromBucket)
      ? initialFromBucket
      : 'emergency';
    let nextTo = BUCKET_OPTIONS.some((b) => b.id === initialToBucket)
      ? initialToBucket
      : 'wants';
    if (nextTo === nextFrom && nextFrom !== 'sinking') {
      nextTo = nextFrom === 'wants' ? 'emergency' : 'wants';
    }
    const firstFundId = sinkingFundList[0]?.id || '';
    const secondFundId = sinkingFundList[1]?.id || firstFundId;

    setFromBucket(nextFrom);
    setToBucket(nextTo);
    setFromSinkingFundId(nextFrom === 'sinking' ? firstFundId : '');
    setToSinkingFundId(
      nextTo === 'sinking' ? (nextFrom === 'sinking' ? secondFundId : firstFundId) : '',
    );
    setAmount('');
    setTransferDate(defaultDateForViewedMonth(plan?.year, plan?.month));
    setNote('');
    setErrorMsg('');
    setStatusMsg('');
  }, [isOpen, initialFromBucket, initialToBucket, plan?.year, plan?.month, sinkingFundList]);

  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        onClose?.();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  const monthTransfers = useMemo(() => {
    if (Array.isArray(plan?.monthBucketTransfers)) {
      return plan.monthBucketTransfers;
    }
    if (!Array.isArray(bucketTransfers) || !plan?.year || !plan?.month) {
      return [];
    }
    const prefix = `${plan.year}-${String(plan.month).padStart(2, '0')}`;
    return bucketTransfers
      .filter((tr) => String(tr.transfer_date || '').slice(0, 7) === prefix)
      .sort((a, b) => {
        const dCmp = String(b.transfer_date || '').localeCompare(String(a.transfer_date || ''));
        if (dCmp !== 0) return dCmp;
        return String(b.created_at || '').localeCompare(String(a.created_at || ''));
      });
  }, [plan, bucketTransfers]);

  if (!isOpen) return null;

  const todayYmd = format(new Date(), 'yyyy-MM-dd');
  const yesterdayYmd = format(subDays(new Date(), 1), 'yyyy-MM-dd');

  const getAvailableForSide = (bucket, fundId) => {
    if (bucket === 'sinking') {
      if (fundId && sinkingFundMap.has(fundId)) {
        return sinkingFundMap.get(fundId).effectiveSaved;
      }
      return bucketAvailableMap.sinking;
    }
    return bucketAvailableMap[bucket] ?? 0;
  };

  const handleFromBucketChange = (next) => {
    setFromBucket(next);
    setErrorMsg('');
    setStatusMsg('');
    if (next === 'sinking') {
      const candidate =
        sinkingFundList.find((f) => !(toBucket === 'sinking' && f.id === toSinkingFundId))?.id ||
        sinkingFundList[0]?.id ||
        '';
      setFromSinkingFundId(candidate);
    } else {
      setFromSinkingFundId('');
    }
  };

  const handleToBucketChange = (next) => {
    setToBucket(next);
    setErrorMsg('');
    setStatusMsg('');
    if (next === 'sinking') {
      const candidate =
        sinkingFundList.find((f) => !(fromBucket === 'sinking' && f.id === fromSinkingFundId))
          ?.id ||
        sinkingFundList[0]?.id ||
        '';
      setToSinkingFundId(candidate);
    } else {
      setToSinkingFundId('');
    }
  };

  const handleSwapDirection = () => {
    setFromBucket(toBucket);
    setToBucket(fromBucket);
    setFromSinkingFundId(toSinkingFundId);
    setToSinkingFundId(fromSinkingFundId);
    setErrorMsg('');
    setStatusMsg('');
  };

  const validationError = (() => {
    if (fromBucket === 'sinking' && sinkingFundList.length === 0) {
      return 'No active sinking funds available to transfer from.';
    }
    if (toBucket === 'sinking' && sinkingFundList.length === 0) {
      return 'No active sinking funds available to transfer to.';
    }
    if (fromBucket === 'sinking' && !fromSinkingFundId) {
      return 'Select a source sinking fund.';
    }
    if (toBucket === 'sinking' && !toSinkingFundId) {
      return 'Select a destination sinking fund.';
    }
    if (fromBucket !== 'sinking' && fromBucket === toBucket) {
      return 'Source and destination buckets must be different.';
    }
    if (
      fromBucket === 'sinking' &&
      toBucket === 'sinking' &&
      fromSinkingFundId === toSinkingFundId
    ) {
      return 'Source and destination sinking funds must be different.';
    }
    return '';
  })();

  const handleSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setStatusMsg('');

    if (validationError) {
      setErrorMsg(validationError);
      return;
    }

    const parsedAmount = Number(amount);
    if (!amount || !Number.isFinite(parsedAmount) || parsedAmount <= 0) {
      setErrorMsg('Enter a transfer amount greater than 0.');
      return;
    }

    if (!/^\d{4}-\d{2}-\d{2}$/.test(transferDate)) {
      setErrorMsg('Select a valid transfer date.');
      return;
    }

    if (!onAddBucketTransfer) {
      setErrorMsg('Transfers are unavailable until budget transfer handlers are connected.');
      return;
    }

    const res = await onAddBucketTransfer({
      transfer_date: transferDate,
      from_bucket: fromBucket,
      from_sinking_fund_id: fromBucket === 'sinking' ? fromSinkingFundId : null,
      to_bucket: toBucket,
      to_sinking_fund_id: toBucket === 'sinking' ? toSinkingFundId : null,
      amount: Math.round(parsedAmount * 100) / 100,
      note: note.trim() || null,
    });

    if (res?.error) {
      const msg =
        typeof res.error === 'string'
          ? res.error
          : res.error?.message || 'Could not record bucket transfer.';
      setErrorMsg(msg);
      return;
    }

    setAmount('');
    setNote('');
    setStatusMsg('Transfer recorded.');
  };

  const handleDelete = async (id) => {
    if (!onDeleteBucketTransfer || !id) return;
    setDeletingId(id);
    setErrorMsg('');
    setStatusMsg('');
    const res = await onDeleteBucketTransfer(id);
    setDeletingId(null);
    if (res?.error) {
      const msg =
        typeof res.error === 'string'
          ? res.error
          : res.error?.message || 'Could not undo transfer.';
      setErrorMsg(msg);
    }
  };

  const formatEndpoint = (bucket, fundId) => {
    if (bucket === 'sinking') {
      const f = fundId ? sinkingFundMap.get(fundId) : null;
      return f ? `Sinking: ${f.name}` : 'Sinking Fund';
    }
    return BUCKET_LABELS[bucket] || bucket;
  };

  const handleBackdropClick = (event) => {
    if (event.target === event.currentTarget) {
      onClose?.();
    }
  };

  return (
    <div className="ww-bt-backdrop" onClick={handleBackdropClick} role="presentation">
      <div
        className="ww-bt-panel"
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
      >
        <div className="ww-bt-header">
          <div className="ww-bt-title-wrap">
            <span className="ww-bt-badge-icon" aria-hidden="true">
              <ArrowLeftRight size={18} />
            </span>
            <div>
              <h2 id={titleId}>Bucket Transfer</h2>
              <p className="ww-bt-subtitle">
                Move funds between Emergency, Grocery, Utilities, Wants, and Sinking Funds
              </p>
            </div>
          </div>
          <button
            type="button"
            className="ww-bt-close"
            onClick={onClose}
            aria-label="Close transfer modal"
          >
            <X size={16} />
          </button>
        </div>

        <form className="ww-bt-form" onSubmit={handleSubmit}>
          <div className="ww-bt-direction-row">
            <div className="ww-bt-bucket-col">
              <label className="ww-bt-field" htmlFor={fromId}>
                <span>From Bucket</span>
                <select
                  id={fromId}
                  value={fromBucket}
                  onChange={(e) => handleFromBucketChange(e.target.value)}
                >
                  {BUCKET_OPTIONS.map((b) => (
                    <option key={`from-${b.id}`} value={b.id}>
                      {b.label} ({fmt(bucketAvailableMap[b.id] ?? 0)})
                    </option>
                  ))}
                </select>
              </label>

              {fromBucket === 'sinking' && (
                <label className="ww-bt-field" htmlFor={fromFundId}>
                  <span>Source Sinking Fund</span>
                  <select
                    id={fromFundId}
                    value={fromSinkingFundId}
                    onChange={(e) => {
                      setFromSinkingFundId(e.target.value);
                      setErrorMsg('');
                    }}
                    disabled={sinkingFundList.length === 0}
                  >
                    {sinkingFundList.length === 0 ? (
                      <option value="">No active sinking funds</option>
                    ) : (
                      sinkingFundList.map((f) => (
                        <option key={`from-sf-${f.id}`} value={f.id}>
                          {f.name} ({fmt(f.effectiveSaved)})
                        </option>
                      ))
                    )}
                  </select>
                </label>
              )}

              <span className="ww-bt-avail-hint tabular-nums">
                Available: {fmt(getAvailableForSide(fromBucket, fromSinkingFundId))}
              </span>
            </div>

            <button
              type="button"
              className="ww-bt-swap-btn"
              onClick={handleSwapDirection}
              aria-label="Swap source and destination buckets"
              title="Swap direction"
            >
              <ArrowLeftRight size={16} aria-hidden="true" />
            </button>

            <div className="ww-bt-bucket-col">
              <label className="ww-bt-field" htmlFor={toId}>
                <span>To Bucket</span>
                <select
                  id={toId}
                  value={toBucket}
                  onChange={(e) => handleToBucketChange(e.target.value)}
                >
                  {BUCKET_OPTIONS.map((b) => (
                    <option key={`to-${b.id}`} value={b.id}>
                      {b.label} ({fmt(bucketAvailableMap[b.id] ?? 0)})
                    </option>
                  ))}
                </select>
              </label>

              {toBucket === 'sinking' && (
                <label className="ww-bt-field" htmlFor={toFundId}>
                  <span>Destination Sinking Fund</span>
                  <select
                    id={toFundId}
                    value={toSinkingFundId}
                    onChange={(e) => {
                      setToSinkingFundId(e.target.value);
                      setErrorMsg('');
                    }}
                    disabled={sinkingFundList.length === 0}
                  >
                    {sinkingFundList.length === 0 ? (
                      <option value="">No active sinking funds</option>
                    ) : (
                      sinkingFundList.map((f) => (
                        <option key={`to-sf-${f.id}`} value={f.id}>
                          {f.name} ({fmt(f.effectiveSaved)})
                        </option>
                      ))
                    )}
                  </select>
                </label>
              )}

              <span className="ww-bt-avail-hint tabular-nums">
                Current: {fmt(getAvailableForSide(toBucket, toSinkingFundId))}
              </span>
            </div>
          </div>

          <div className="ww-bt-inputs-grid">
            <label className="ww-bt-field" htmlFor={amountId}>
              <span>Amount (₱)</span>
              <input
                id={amountId}
                type="number"
                min="0.01"
                step="0.01"
                placeholder="0.00"
                className="tabular-nums"
                value={amount}
                onChange={(e) => {
                  setAmount(e.target.value);
                  setErrorMsg('');
                  setStatusMsg('');
                }}
                required
              />
            </label>

            <div className="ww-bt-field">
              <div className="ww-bt-date-head">
                <label htmlFor={dateId}>Date</label>
                <div className="ww-bt-quick-dates" role="group" aria-label="Quick transfer dates">
                  <button
                    type="button"
                    className={`ww-bt-quick-pill ${transferDate === todayYmd ? 'active' : ''}`}
                    onClick={() => setTransferDate(todayYmd)}
                  >
                    Today
                  </button>
                  <button
                    type="button"
                    className={`ww-bt-quick-pill ${transferDate === yesterdayYmd ? 'active' : ''}`}
                    onClick={() => setTransferDate(yesterdayYmd)}
                  >
                    Yesterday
                  </button>
                </div>
              </div>
              <input
                id={dateId}
                type="date"
                value={transferDate}
                onChange={(e) => {
                  setTransferDate(e.target.value);
                  setErrorMsg('');
                  setStatusMsg('');
                }}
                required
              />
            </div>

            <label className="ww-bt-field ww-bt-field-full" htmlFor={noteId}>
              <span>Note (optional)</span>
              <input
                id={noteId}
                type="text"
                placeholder="e.g. Cover extra Meralco bill, lock EF savings"
                value={note}
                onChange={(e) => setNote(e.target.value)}
                maxLength={140}
              />
            </label>
          </div>

          {(errorMsg || validationError) && (
            <div className="ww-bt-alert is-error" role="alert">
              {errorMsg || validationError}
            </div>
          )}

          {statusMsg && !errorMsg && (
            <div className="ww-bt-alert is-success" role="status">
              <CheckCircle2 size={14} aria-hidden="true" />
              <span>{statusMsg}</span>
            </div>
          )}

          <div className="ww-bt-actions">
            <button type="button" className="ww-bt-btn-secondary" onClick={onClose}>
              Close
            </button>
            <button
              type="submit"
              className="ww-bt-btn-primary"
              disabled={saving || Boolean(validationError)}
            >
              <ArrowLeftRight size={14} aria-hidden="true" />
              <span>{saving ? 'Transferring...' : 'Record Transfer'}</span>
            </button>
          </div>
        </form>

        <div className="ww-bt-history">
          <div className="ww-bt-history-head">
            <h3>This Month&apos;s Transfers</h3>
            <span className="ww-bt-history-count tabular-nums">{monthTransfers.length}</span>
          </div>

          {monthTransfers.length === 0 ? (
            <p className="ww-bt-history-empty">No bucket transfers recorded for this month.</p>
          ) : (
            <ul className="ww-bt-history-list">
              {monthTransfers.map((tr) => {
                const fromLabel = formatEndpoint(tr.from_bucket, tr.from_sinking_fund_id);
                const toLabel = formatEndpoint(tr.to_bucket, tr.to_sinking_fund_id);
                const isDeleting = deletingId === tr.id;
                return (
                  <li key={tr.id} className="ww-bt-history-item">
                    <div className="ww-bt-history-meta">
                      <span className="ww-bt-history-route">
                        {fromLabel} &rarr; {toLabel}
                      </span>
                      <span className="ww-bt-history-sub">
                        {formatDate(tr.transfer_date, 'MMM d, yyyy')}
                        {tr.note ? ` · ${tr.note}` : ''}
                      </span>
                    </div>
                    <div className="ww-bt-history-right">
                      <span className="ww-bt-history-amt tabular-nums">{fmt(tr.amount)}</span>
                      {onDeleteBucketTransfer && (
                        <button
                          type="button"
                          className="ww-bt-delete-btn"
                          onClick={() => handleDelete(tr.id)}
                          disabled={saving || isDeleting}
                          aria-label={`Undo transfer ${fromLabel} to ${toLabel}`}
                          title="Undo / Delete transfer"
                        >
                          <Trash2 size={13} aria-hidden="true" />
                        </button>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      </div>
    </div>
  );
}
