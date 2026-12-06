import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  ChevronDown,
  ChevronUp,
  Copy,
  Download,
  FileText,
  Printer,
  Sparkles,
  X,
} from 'lucide-react';
import { buildAiFinanceMarkdown, buildAiFinancePrintHtml } from '../utils/aiFinanceExport';
import { todayLocalYmd } from '../utils/budgetMath';
import './AiExportModal.css';

function slugifyPeriod(periodLabel) {
  const cleaned = String(periodLabel || 'report')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '');
  return cleaned || 'report';
}

function formatBytes(chars) {
  if (chars < 1024) return `${chars} B`;
  return `${(chars / 1024).toFixed(1)} KB`;
}

export default function AiExportModal({
  isOpen,
  onClose,
  periodLabel,
  plan,
  budgetSettings,
  cashOnHand,
  recurring = [],
  sinkingFunds = [],
  monthExpenses = [],
  monthIncome = [],
  categories = [],
}) {
  const [copied, setCopied] = useState(false);
  const [statusMessage, setStatusMessage] = useState('');
  const [showPreview, setShowPreview] = useState(true);
  const copyTimerRef = useRef(null);

  const generatedDate = useMemo(() => todayLocalYmd(), [isOpen]);

  const markdownReport = useMemo(() => {
    if (!isOpen) return '';
    return buildAiFinanceMarkdown({
      periodLabel,
      generatedDate,
      plan,
      budgetSettings,
      cashOnHand,
      recurring,
      sinkingFunds,
      monthExpenses,
      monthIncome,
      categories,
    });
  }, [
    isOpen,
    periodLabel,
    generatedDate,
    plan,
    budgetSettings,
    cashOnHand,
    recurring,
    sinkingFunds,
    monthExpenses,
    monthIncome,
    categories,
  ]);

  const reportStats = useMemo(() => {
    if (!markdownReport) {
      return { sizeLabel: '0 B', lineCount: 0, sectionCount: 0 };
    }
    const lines = markdownReport.split('\n');
    const sectionCount = lines.filter((l) => l.startsWith('## ')).length;
    return {
      sizeLabel: formatBytes(markdownReport.length),
      lineCount: lines.length,
      sectionCount,
    };
  }, [markdownReport]);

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

  useEffect(() => {
    if (!isOpen) {
      setCopied(false);
      setStatusMessage('');
    }
    return () => {
      if (copyTimerRef.current) {
        clearTimeout(copyTimerRef.current);
      }
    };
  }, [isOpen]);

  if (!isOpen) return null;

  const handleBackdropClick = (event) => {
    if (event.target === event.currentTarget) {
      onClose?.();
    }
  };

  const handleCopyForGemini = async () => {
    let success = false;
    try {
      if (navigator?.clipboard?.writeText) {
        await navigator.clipboard.writeText(markdownReport);
        success = true;
      }
    } catch {
      success = false;
    }

    if (!success) {
      try {
        const textarea = document.createElement('textarea');
        textarea.value = markdownReport;
        textarea.setAttribute('readonly', '');
        textarea.style.position = 'fixed';
        textarea.style.top = '-9999px';
        textarea.style.left = '-9999px';
        document.body.appendChild(textarea);
        textarea.select();
        success = document.execCommand('copy');
        document.body.removeChild(textarea);
      } catch {
        success = false;
      }
    }

    if (success) {
      setCopied(true);
      setStatusMessage('Copied to clipboard!');
      if (copyTimerRef.current) clearTimeout(copyTimerRef.current);
      copyTimerRef.current = setTimeout(() => {
        setCopied(false);
        setStatusMessage('');
      }, 2800);
    } else {
      setStatusMessage('Unable to access clipboard. Use Download .md instead.');
    }
  };

  const handleDownloadMarkdown = () => {
    const slug = slugifyPeriod(periodLabel);
    const filename = `wallet-watch-ai-report-${slug}.md`;
    const blob = new Blob([markdownReport], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    setStatusMessage(`Downloaded ${filename}`);
  };

  const handlePrintPdf = () => {
    const html = buildAiFinancePrintHtml(markdownReport, periodLabel);
    const win = window.open('', '_blank');
    if (!win) {
      setStatusMessage('Pop-up blocked. Please allow pop-ups to print or save as PDF.');
      return;
    }
    try {
      win.opener = null;
    } catch {
      // Ignore read-only opener environments
    }
    win.document.open();
    win.document.write(html);
    win.document.close();
    win.focus();
    setTimeout(() => {
      try {
        win.print();
      } catch {
        // Ignore if user closed print window immediately
      }
    }, 150);
  };

  return (
    <div
      className="ww-ai-backdrop"
      role="presentation"
      onClick={handleBackdropClick}
    >
      <div
        className="ww-ai-panel"
        role="dialog"
        aria-modal="true"
        aria-labelledby="ai-export-modal-title"
      >
        <div className="ww-ai-header">
          <div className="ww-ai-title-wrap">
            <span className="ww-ai-badge-icon" aria-hidden="true">
              <Sparkles size={18} />
            </span>
            <div>
              <h2 id="ai-export-modal-title">Export for AI Analysis</h2>
              <p className="ww-ai-subtitle">
                {periodLabel || 'Selected Period'} · Ready for Gemini Web App or PDF
              </p>
            </div>
          </div>
          <button
            type="button"
            className="ww-ai-close"
            onClick={onClose}
            aria-label="Close AI export modal"
          >
            <X size={18} />
          </button>
        </div>

        <div className="ww-ai-kpi-strip" aria-label="Report summary">
          <div className="ww-ai-kpi-pill">
            <span className="ww-ai-kpi-label">Sections</span>
            <strong className="ww-ai-kpi-value">{reportStats.sectionCount}</strong>
          </div>
          <div className="ww-ai-kpi-pill">
            <span className="ww-ai-kpi-label">Lines</span>
            <strong className="ww-ai-kpi-value">{reportStats.lineCount}</strong>
          </div>
          <div className="ww-ai-kpi-pill">
            <span className="ww-ai-kpi-label">Report Size</span>
            <strong className="ww-ai-kpi-value">{reportStats.sizeLabel}</strong>
          </div>
          <div className="ww-ai-kpi-pill">
            <span className="ww-ai-kpi-label">Transactions</span>
            <strong className="ww-ai-kpi-value">
              {monthIncome.length + monthExpenses.length}
            </strong>
          </div>
        </div>

        <div className="ww-ai-actions">
          <button
            type="button"
            className="ww-ai-btn ww-ai-btn-primary"
            onClick={handleCopyForGemini}
          >
            {copied ? <Check size={16} /> : <Copy size={16} />}
            <span>{copied ? 'Copied to clipboard!' : 'Copy for Gemini'}</span>
          </button>

          <button
            type="button"
            className="ww-ai-btn ww-ai-btn-secondary"
            onClick={handleDownloadMarkdown}
          >
            <Download size={16} />
            <span>Download .md</span>
          </button>

          <button
            type="button"
            className="ww-ai-btn ww-ai-btn-secondary"
            onClick={handlePrintPdf}
          >
            <Printer size={16} />
            <span>Save / Print PDF</span>
          </button>
        </div>

        {statusMessage && (
          <div className="ww-ai-toast" role="status" aria-live="polite">
            <Check size={14} aria-hidden="true" />
            <span>{statusMessage}</span>
          </div>
        )}

        <div className="ww-ai-preview-section">
          <button
            type="button"
            className="ww-ai-preview-toggle"
            onClick={() => setShowPreview((prev) => !prev)}
            aria-expanded={showPreview}
          >
            <span className="ww-ai-preview-toggle-label">
              <FileText size={14} aria-hidden="true" />
              <span>Markdown Preview</span>
            </span>
            {showPreview ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
          </button>

          {showPreview && (
            <div className="ww-ai-preview-box">
              <textarea
                className="ww-ai-preview-text"
                readOnly
                value={markdownReport}
                aria-label="Generated Markdown financial report"
                spellCheck={false}
              />
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
