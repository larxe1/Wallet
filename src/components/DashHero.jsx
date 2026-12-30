import React, { useState } from 'react';
import { Minus, Plus } from 'lucide-react';
import AnimatedNumber from './AnimatedNumber';
import { formatCurrency } from '../utils/format';

// Wants pacing under the balance: today (current month only) and the month.
export function getHeroPacing(plan) {
  if (!plan) return null;
  const left = Number(plan.wantsLeftMonth) || 0;
  const compact = (value) => formatCurrency(Math.abs(value), { compact: true });
  const month = left < 0 ? `over ${compact(left)} this month` : `${compact(left)} left this month`;

  if (!plan.isCurrentMonth) {
    return { text: month.charAt(0).toUpperCase() + month.slice(1), alert: left < 0 };
  }

  const todayLeft = Number(plan.todayWantsRemaining) || 0;
  const today = plan.isOverToday ? `Over ${compact(todayLeft)} today` : `${compact(todayLeft)} left today`;
  return { text: `${today} · ${month}`, alert: Boolean(plan.isOverToday) || left < 0 };
}

// The only thing the Dashboard leads with: balance, wants pacing, two log buttons.
export default function DashHero({ cashOnHand = null, plan = null, onQuickAdd }) {
  const [allTime, setAllTime] = useState(false);
  const period = allTime ? cashOnHand?.allTime : cashOnHand?.thisMonth;
  const balance = Number(period?.balance) || 0;
  const pacing = allTime ? null : getHeroPacing(plan);

  return (
    <section className="dash-hero" aria-label="Cash on hand">
      <div className="dash-hero-top">
        <span className="dash-hero-label">
          {period?.hasUnpostedRecurring ? 'Cash on hand · incl. recurring' : 'Cash on hand'}
        </span>
        <button
          type="button"
          className="dash-hero-period"
          onClick={() => setAllTime((prev) => !prev)}
          aria-label="Switch period"
        >
          {allTime ? 'All time' : 'This month'}
        </button>
      </div>

      <div className={`dash-hero-balance tabular-nums ${balance < 0 ? 'is-negative' : ''}`}>
        <AnimatedNumber value={balance} />
      </div>

      {pacing && (
        <p className={`dash-hero-pacing tabular-nums ${pacing.alert ? 'is-alert' : ''}`}>
          {pacing.text}
        </p>
      )}

      <div className="dash-hero-actions">
        <button
          type="button"
          className="dash-hero-btn is-expense"
          onClick={() => onQuickAdd?.('expense')}
        >
          <Minus size={16} aria-hidden="true" />
          <span>Expense</span>
        </button>
        <button
          type="button"
          className="dash-hero-btn is-income"
          onClick={() => onQuickAdd?.('income')}
        >
          <Plus size={16} aria-hidden="true" />
          <span>Income</span>
        </button>
      </div>
    </section>
  );
}
