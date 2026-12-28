import React, { useEffect, useRef } from 'react';
import { Sparkles, X } from 'lucide-react';
import { formatDate } from '../utils/format';
import './ChangelogModal.css';

const CHANGELOG = [
  {
    version: 'v2.1.0',
    date: '2026-12-28',
    changes: [
      'Minimal Dashboard on Web and Android: opens to Cash on Hand, Expense and Income buttons, and recent transactions, with everything else collapsed into single-line rows',
      'Android home widget now shows only your most recent expense plus Expense, Income, and Debt buttons',
      'Android Quick Log has an always-visible calculator keypad with a live result',
      'Shorter labels and helper text across the app, and leftover Privacy Mode masking code removed',
    ],
  },
  {
    version: 'v2.0.2',
    date: '2026-12-25',
    changes: [
      'Added a direct in-app Android APK self-updater with automatic update detection from GitHub Releases CDN, streaming download with SHA-256 and signing-key verification, automatic resume after granting install permission, and Android 14/15 PackageInstaller support without Obtainium',
      'Enforced CI version lockstep between version.json and android/app/build.gradle.kts and added APK byte size and SHA-256 metadata to published release version.json',
    ],
  },
  {
    version: 'v2.0.1',
    date: '2026-12-25',
    changes: [
      'Fixed Android clean release builds by splitting DashboardViewModel.refresh() into smaller helper functions to prevent a Kotlin coroutine compiler out-of-memory error in CI',
      'Increased Gradle and Kotlin daemon heap settings in android/gradle.properties for reliable CI builds',
    ],
  },
  {
    version: 'v2.0.0',
    date: '2026-12-24',
    changes: [
      'Refined navigation and layout: mobile 5-tab bottom dock with Debts and Settings in the top bar, Settings reorganized into 3 focused tabs, Android in-app alerts bell and debt badge, restored emerald focus-visible outlines, collapsible Budget Plan cards, and sticky date headers on Web Expenses',
      'Added faster logging workflows: 1-tap expense templates, global quick-add shortcut across pages, shared active month across views, and bulk actions on transaction ledgers',
      'Added smarter financial controls: per-category monthly caps, net Free Cash position, compact numbers-only month comparison pills, and two-way debts tracking both money owed to you and money you owe',
      'Added data safety tools: receipt photo attachments, JSON backup restore, and bank/card CSV statement import',
    ],
  },
  {
    version: 'v1.9.0',
    date: '2026-12-23',
    changes: [
      'Added configurable prior-month leftover Wants auto-sweep (50/50 Wants and Emergency default, 100% Emergency Fund, 100% Next Month Wants, or Manual Only), tracked separately from your flat or percentage Emergency Fund reserve',
      'Added a clear note in the Month-End Closeout Wizard explaining how remaining Wants leftovers auto-sweep next month without double-counting manual sweeps',
      'Fixed same-day transaction sorting across Expenses, Income, and Global Search so newly logged entries appear first',
      'Fixed the Android Quick Log calculator cursor position',
    ],
  },
  {
    version: 'v1.8.0',
    date: '2026-12-21',
    changes: [
      'Added Group Split to Auto-Debt across Web and Android (1 Group Debt or Per Person, equal or custom, centavo-exact math, and auto-inferred refund bucket)',
      'Removed Privacy Mode across Web, Android, and Home Widget so balances stay visible by default',
      'Added Web Upcoming Bill Alerts bell with per-day dismiss, overdue debt alerts, optional browser notifications, and 20-second throttled cross-device auto-refresh',
      'Added Undo Delete toasts/snackbars, Duplicate Expense/Income actions, and Save & Add Another on Web forms',
      'Added Android swipe-to-delete/duplicate, sticky date headers, large widget mode, app shortcuts, notification snooze/mark-paid actions, backup JSON verifier, and AI export in JSON and HTML',
    ],
  },
  {
    version: 'v1.7.1',
    date: '2026-12-14',
    changes: [
      'Fixed narrow-phone layout crowding, mid-word wrapping, and text truncation across the Android app',
      'Improved Overview Budget header, pacing tiles, Emergency Fund row, Sinking Funds cards, segmented controls, and modal action buttons',
    ],
  },
  {
    version: 'v1.7.0',
    date: '2026-12-12',
    changes: [
      'Added smart category auto-sorting backed by keyword stats and past expense memory',
      'Added inline budget forecast modeling across Web and Android',
    ],
  },
  {
    version: 'v1.6.0',
    date: '2026-12-08',
    changes: [
      'Added Debts & Repayments tracking with optional linked income deposits and allocation routing',
      'Included debts and debt payments in full JSON backups',
    ],
  },
  {
    version: 'v1.5.0',
    date: '2026-12-05',
    changes: [
      'Added Credit Card billing cycle statements with cutoff coverage windows, due-date overrides, and paid status toggles',
      'Added All-Time Global Search with multi-filters and formula-safe CSV export',
      'Added Data Safety backup export and validation tooling',
    ],
  },
  {
    version: 'v1.4.2',
    date: '2026-12-02',
    changes: [
      'Included scheduled recurring income in Monthly Income KPI with posted and scheduled breakdown',
      'Added real Today and This Week (Mon-Sun) Wants Budget pacing with overspend flagging and Tomorrow+ pace',
      'Updated Android home-screen widget to remove monthly spend and show your most recent logged expense',
      'Added grocery budget slider, windfall income splits, month-end auto-sweep, and per-source Emergency Fund breakdowns',
    ],
  },
  {
    version: 'v1.4.1',
    date: '2026-12-01',
    changes: [
      'Simplified the Budget card and removed subcaptions',
      'Added itemized breakdowns on hover or tap so you can inspect every commitment and income line item',
      'Separated existing Cash Only balances from Budget income and added editable allocation routing (Cash Only, Monthly Budget, Wants, Emergency Fund, or Sinking Fund)',
      'Replaced Web category emojis with vector icons across pickers, ledgers, charts, and search',
    ],
  },
  {
    version: 'v1.4.0',
    date: '2026-12-01',
    changes: [
      'Added zero-based Monthly Money Left waterfall and Wants budget pacing (monthly, weekly, daily)',
      'Added Sinking Funds with target dates, cadences, monthly overrides, and quick top-ups',
      'Added Variable / Capped Bills with instant overage tracking and one-tap settlement spillover',
      'Replaced the 1-31 recurring day grid with calendar anchor dates, End of Month clamping, Flexible Monthly, Semi-Annual, and Annual schedules',
      'Prevented duplicate recurring projections on Calendar and added an Anytime This Month checklist',
      'Set Web Dashboard to Visible by default, clarified Cash on Hand vs Monthly Income and Spent, and removed entry count labels',
    ],
  },
  {
    version: 'v1.3.0',
    date: '2026-11-29',
    changes: [
      'Switched to single-wallet mode across Dashboard, ledgers, forms, and Settings',
      'Archived Aug–Nov 2026 transaction history; ledger navigation starts December 2026',
    ],
  },
  {
    version: 'v1.1.0',
    date: '2026-08-09',
    changes: [
      'Added drag-and-drop reordering for Payment Methods',
      'Added inline calculator to Expense and Income forms',
      'Renamed app to Money Tracker',
      'Removed emojis from the sidebar for a cleaner look',
    ],
  },
  {
    version: 'v1.0.1',
    date: '2026-08-07',
    changes: [
      'Fixed layout wrapping on Recurring page',
      'Removed highlighted background from wallet badges',
      'Added multi-select filtering for Payment Methods',
    ],
  },
  {
    version: 'v1.0.0',
    date: '2026-08-06',
    changes: [
      'Initial release of WalletWatch (now Money Tracker)',
      'Added basic expense and income tracking',
      'Added Dashboard with privacy mode toggle',
      'Added recurring transactions support',
    ],
  },
];

const ChangelogModal = ({ isOpen, onClose }) => {
  const dialogRef = useRef(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (isOpen) {
      if (!dialog.open) {
        dialog.showModal();
      }
    } else if (dialog.open) {
      dialog.close();
    }
  }, [isOpen]);

  const handleBackdropClick = (e) => {
    if (e.target === dialogRef.current) {
      onClose();
    }
  };

  const handleCancel = (e) => {
    e.preventDefault();
    onClose();
  };

  return (
    <dialog
      ref={dialogRef}
      className="changelog-dialog"
      aria-labelledby="changelog-modal-title"
      onClick={handleBackdropClick}
      onCancel={handleCancel}
    >
      <div className="changelog-modal">
        <div className="changelog-header">
          <div className="changelog-title-group">
            <span className="changelog-icon" aria-hidden="true">
              <Sparkles size={18} />
            </span>
            <div>
              <h2 id="changelog-modal-title">Money Tracker Release Notes</h2>
              <p className="changelog-subtitle">Version history & recent refinements</p>
            </div>
          </div>
          <button
            type="button"
            className="changelog-close-btn"
            onClick={onClose}
            aria-label="Close release notes"
          >
            <X size={18} />
          </button>
        </div>

        <div className="changelog-list">
          {CHANGELOG.map((release, index) => (
            <section key={release.version} className="changelog-item">
              <div className="release-meta">
                <span className={`release-version ${index === 0 ? 'is-latest' : ''}`}>
                  {release.version}
                </span>
                <span className="release-date tabular-nums">{formatDate(release.date)}</span>
                {index === 0 && <span className="release-tag">Latest</span>}
              </div>
              <ul className="release-changes">
                {release.changes.map((change, idx) => (
                  <li key={idx}>{change}</li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      </div>
    </dialog>
  );
};

export default ChangelogModal;
