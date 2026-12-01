import React, { useState, useRef, useEffect } from 'react';
import { Plus, ArrowUpRight, ArrowDownLeft, Wallet } from 'lucide-react';
import { motion, AnimatePresence } from 'motion/react';
import AnimatedNumber from './AnimatedNumber';
import './BalanceCard.css';

export default function BalanceCard({
  walletName = 'Cash on Hand',
  walletColor = '#28C991',
  cashOnHand = null,
  monthLabel = '',
  totalIncome = 0,
  totalExpenses = 0,
  isPrivacyMode = false,
  onQuickAdd,
}) {
  const [periodMode, setPeriodMode] = useState('month');
  const [quickMenuOpen, setQuickMenuOpen] = useState(false);
  const menuRef = useRef(null);

  const isMonthMode = periodMode === 'month';
  const activeData = isMonthMode ? cashOnHand?.thisMonth : cashOnHand?.allTime;
  const inflow = activeData ? Number(activeData.inflow) || 0 : Number(totalIncome) || 0;
  const outflow = activeData ? Number(activeData.outflow) || 0 : Number(totalExpenses) || 0;
  const balance = activeData ? Number(activeData.balance) || 0 : inflow - outflow;
  const hasUnpostedRecurring = Boolean(activeData?.hasUnpostedRecurring);
  const isNegative = balance < 0;

  useEffect(() => {
    if (!quickMenuOpen) return;
    const handleOutside = (e) => {
      if (menuRef.current && !menuRef.current.contains(e.target)) {
        setQuickMenuOpen(false);
      }
    };
    const handleEsc = (e) => {
      if (e.key === 'Escape') setQuickMenuOpen(false);
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleEsc);
    };
  }, [quickMenuOpen]);

  const handleQuickAddToggle = (e) => {
    e.stopPropagation();
    setQuickMenuOpen((prev) => !prev);
  };

  const handleAction = (type, e) => {
    e.stopPropagation();
    setQuickMenuOpen(false);
    if (onQuickAdd) onQuickAdd(type);
  };

  return (
    <div
      className="balance-card"
      style={{ '--wallet-color': walletColor }}
    >
      {/* Clipped decorative mesh & curved SVG light waves */}
      <div className="bc-decor" aria-hidden="true">
        <svg
          className="bc-wave-svg"
          viewBox="0 0 360 220"
          preserveAspectRatio="none"
          fill="none"
        >
          <path
            d="M-20 148 C 60 95, 165 185, 255 110 C 310 64, 345 48, 385 60 L 385 240 L -20 240 Z"
            fill="url(#bcWaveGrad1)"
          />
          <path
            d="M-20 175 C 80 120, 195 205, 310 132 C 340 112, 365 96, 385 104"
            stroke="rgba(255, 255, 255, 0.16)"
            strokeWidth="1.5"
          />
          <path
            d="M30 -10 C 120 45, 210 10, 345 85"
            stroke="rgba(200, 248, 101, 0.18)"
            strokeWidth="1.2"
          />
          <defs>
            <linearGradient id="bcWaveGrad1" x1="0" y1="60" x2="360" y2="220" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="rgba(255, 255, 255, 0.10)" />
              <stop offset="100%" stopColor="rgba(9, 17, 15, 0.22)" />
            </linearGradient>
          </defs>
        </svg>
      </div>

      {/* Card header */}
      <div className="bc-header">
        <div className="bc-wallet-pill">
          <span
            className="bc-wallet-dot"
            style={{ backgroundColor: walletColor }}
          />
          <Wallet size={13} aria-hidden="true" />
          <span className="bc-title">{walletName}</span>
        </div>

        <div className="bc-header-actions">
          <div className="bc-period-toggle" role="group" aria-label="Cash on hand period">
            <button
              type="button"
              className={`bc-period-btn ${isMonthMode ? 'active' : ''}`}
              aria-pressed={isMonthMode}
              onClick={() => setPeriodMode('month')}
            >
              This Month
            </button>
            <button
              type="button"
              className={`bc-period-btn ${!isMonthMode ? 'active' : ''}`}
              aria-pressed={!isMonthMode}
              onClick={() => setPeriodMode('all_time')}
            >
              All Time
            </button>
          </div>

          {onQuickAdd && (
            <div className="bc-quick-add-wrap" ref={menuRef}>
              <button
                type="button"
                className={`bc-quick-add-btn ${quickMenuOpen ? 'open' : ''}`}
                onClick={handleQuickAddToggle}
                aria-label="Quick add transaction"
                aria-expanded={quickMenuOpen}
                aria-haspopup="menu"
                title="Quick add transaction"
              >
                <Plus size={17} strokeWidth={2.5} />
              </button>

              <AnimatePresence>
                {quickMenuOpen && (
                  <motion.div
                    className="bc-quick-menu"
                    role="menu"
                    initial={{ opacity: 0, y: -6, scale: 0.95 }}
                    animate={{ opacity: 1, y: 0, scale: 1 }}
                    exit={{ opacity: 0, y: -6, scale: 0.95 }}
                    transition={{ duration: 0.16, ease: [0.16, 1, 0.3, 1] }}
                  >
                    <button
                      type="button"
                      role="menuitem"
                      className="bc-quick-menu-item"
                      onClick={(e) => handleAction('expense', e)}
                    >
                      <span className="bc-menu-icon expense">
                        <ArrowUpRight size={14} />
                      </span>
                      <span>Add Expense</span>
                    </button>
                    <button
                      type="button"
                      role="menuitem"
                      className="bc-quick-menu-item"
                      onClick={(e) => handleAction('income', e)}
                    >
                      <span className="bc-menu-icon income">
                        <ArrowDownLeft size={14} />
                      </span>
                      <span>Add Income</span>
                    </button>
                  </motion.div>
                )}
              </AnimatePresence>
            </div>
          )}
        </div>
      </div>

      {/* Main Balance */}
      <div className="bc-balance-section">
        <div className="bc-label-row">
          <span className="bc-label">
            {isMonthMode ? 'This Month Balance' : 'All-Time Balance'}
            {isMonthMode && monthLabel ? ` · ${monthLabel}` : ''}
          </span>
          {hasUnpostedRecurring && (
            <span
              className="bc-recurring-pill"
              title="Includes scheduled recurring income and expenses not yet posted"
            >
              Incl. recurring
            </span>
          )}
        </div>
        <div className={`bc-balance ${isNegative && !isPrivacyMode ? 'is-negative' : ''}`}>
          <AnimatedNumber value={balance} masked={isPrivacyMode} />
        </div>
      </div>

      <div className="bc-details">
        <div className="bc-stat">
          <span className="bc-stat-label">
            {isMonthMode ? 'This Month Inflow' : 'All-Time Inflow'}
          </span>
          <span className="bc-stat-value">
            <AnimatedNumber value={inflow} masked={isPrivacyMode} />
          </span>
        </div>
        <div className="bc-stat bc-stat-right">
          <span className="bc-stat-label">
            {isMonthMode ? 'This Month Outflow' : 'All-Time Outflow'}
          </span>
          <span className="bc-stat-value">
            <AnimatedNumber value={outflow} masked={isPrivacyMode} />
          </span>
        </div>
      </div>
    </div>
  );
}
