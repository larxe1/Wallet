import React, { useState, useEffect, useRef } from 'react';
import { Link } from 'react-router-dom';
import { PieChart, Pie, Cell, ResponsiveContainer } from 'recharts';
import { ChevronRight, SlidersHorizontal, EyeOff, RotateCcw } from 'lucide-react';
import AnimatedNumber from './AnimatedNumber';
import { formatCurrency } from '../utils/format';
import './CategoryPieChart.css';

const SLICE_COLORS = [
  '#8E7CF8',
  '#C8F865',
  '#28C991',
  '#38BDF8',
  '#F0B44A',
  '#F06478',
  '#A78BFA',
];

export default function CategoryPieChart({
  data = [],
  allCategories = [],
  excludedCategoryIds = new Set(),
  onToggleExcludeCategory,
  onResetFilter,
  title = 'Category Breakdown',
  isPrivacyMode = false,
  hasActiveFilter = false,
}) {
  const [hoveredIdx, setHoveredIdx] = useState(null);
  const [selectedIdx, setSelectedIdx] = useState(null);
  const [isFilterOpen, setIsFilterOpen] = useState(false);
  const filterPopoverRef = useRef(null);

  useEffect(() => {
    if (!isFilterOpen) return undefined;
    const handleClickOutside = (e) => {
      if (filterPopoverRef.current && !filterPopoverRef.current.contains(e.target)) {
        setIsFilterOpen(false);
      }
    };
    const handleEsc = (e) => {
      if (e.key === 'Escape') {
        setIsFilterOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleEsc);
    };
  }, [isFilterOpen]);

  const safeExcluded =
    excludedCategoryIds instanceof Set
      ? excludedCategoryIds
      : new Set(excludedCategoryIds || []);

  const normalized = (data || [])
    .map((item) => ({
      id: item.category_id || item.id || item.name || item.categoryName,
      name: item.name || item.categoryName || 'Category',
      icon: item.icon || item.categoryIcon,
      value: Number(item.value ?? item.totalAmount) || 0,
    }))
    .filter((item) => item.value > 0);

  const normalizedAll = (allCategories || [])
    .map((item) => ({
      id: item.category_id || item.id || item.name || item.categoryName,
      name: item.name || item.categoryName || 'Category',
      icon: item.icon || item.categoryIcon,
      value: Number(item.value ?? item.totalAmount) || 0,
    }))
    .filter((item) => item.value > 0);

  const excludedInPeriodCount = normalizedAll.filter((c) => safeExcluded.has(c.id)).length;
  const excludedCount =
    normalizedAll.length > 0
      ? excludedInPeriodCount
      : hasActiveFilter
        ? safeExcluded.size
        : 0;
  const canFilter =
    typeof onToggleExcludeCategory === 'function' &&
    (normalizedAll.length > 0 || excludedCount > 0);

  const totalAmount = normalized.reduce((sum, item) => sum + item.value, 0);

  const chartData = normalized.map((item, idx) => ({
    ...item,
    color: SLICE_COLORS[idx % SLICE_COLORS.length],
    totalSum: totalAmount,
    sharePct: totalAmount > 0 ? Math.round((item.value / totalAmount) * 100) : 0,
  }));

  const safeSelectedIdx =
    selectedIdx !== null && selectedIdx < chartData.length ? selectedIdx : null;
  const activeIdx = hoveredIdx !== null ? hoveredIdx : safeSelectedIdx;
  const focusedItem = activeIdx !== null ? chartData[activeIdx] : null;
  const centerLabel = focusedItem ? focusedItem.name : 'Total Spend';
  const centerValue = focusedItem ? focusedItem.value : totalAmount;
  const centerPct =
    focusedItem && totalAmount > 0 ? (focusedItem.value / totalAmount) * 100 : null;
  const categoryCountLabel = `${chartData.length} ${
    chartData.length === 1 ? 'category' : 'categories'
  }`;
  const centerSubtext = focusedItem
    ? `${centerPct !== null ? centerPct.toFixed(1) : '0.0'}%`
    : excludedCount > 0
      ? `${categoryCountLabel} · ${excludedCount} hidden`
      : categoryCountLabel;

  const handleToggleSelect = (idx) => {
    setSelectedIdx((prev) => (prev === idx ? null : idx));
  };

  return (
    <section className="pie-card" aria-label={title}>
      <div className="pie-card-header">
        <h3 className="pie-card-title">{title}</h3>
        <div className="pie-card-header-actions">
          {canFilter && (
            <div className="pie-filter-anchor" ref={filterPopoverRef}>
              <button
                type="button"
                className={`pie-filter-btn ${isFilterOpen || excludedCount > 0 ? 'has-active' : ''}`}
                onClick={() => setIsFilterOpen((prev) => !prev)}
                aria-expanded={isFilterOpen}
                aria-haspopup="dialog"
                aria-label={
                  excludedCount > 0
                    ? `Filter categories (${excludedCount} hidden)`
                    : 'Filter categories'
                }
              >
                <SlidersHorizontal size={12} aria-hidden="true" />
                <span>Filter</span>
                {excludedCount > 0 && (
                  <span className="pie-filter-badge">{excludedCount}</span>
                )}
              </button>

              {isFilterOpen && (
                <div
                  className="pie-filter-popover"
                  role="dialog"
                  aria-label="Filter breakdown categories"
                >
                  <div className="pie-filter-popover-head">
                    <span>Categories</span>
                    {onResetFilter && (
                      <button
                        type="button"
                        className="pie-filter-showall"
                        onClick={onResetFilter}
                        disabled={excludedCount === 0}
                      >
                        <RotateCcw size={11} aria-hidden="true" />
                        <span>Show All</span>
                      </button>
                    )}
                  </div>
                  <div className="pie-filter-list">
                    {normalizedAll.map((cat) => {
                      const isIncluded = !safeExcluded.has(cat.id);
                      return (
                        <label
                          key={cat.id}
                          className={`pie-filter-option ${isIncluded ? '' : 'is-excluded'}`}
                        >
                          <span className="pie-filter-option-left">
                            <input
                              type="checkbox"
                              checked={isIncluded}
                              onChange={() => onToggleExcludeCategory(cat.id)}
                            />
                            <span className="pie-filter-option-name">{cat.name}</span>
                          </span>
                          <span className="pie-filter-option-amt">
                            {formatCurrency(cat.value, {
                              compact: true,
                              masked: isPrivacyMode,
                            })}
                          </span>
                        </label>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          )}
          <Link to="/expenses" className="dash-section-link">
            <span>View All</span>
            <ChevronRight size={14} />
          </Link>
        </div>
      </div>

      {excludedCount > 0 && onResetFilter && (
        <div className="pie-hidden-bar">
          <button
            type="button"
            className="pie-hidden-chip"
            onClick={onResetFilter}
            title="Show all hidden categories"
          >
            <span>{excludedCount} hidden</span>
            <span aria-hidden="true">·</span>
            <span className="pie-hidden-chip-action">Show all</span>
          </button>
        </div>
      )}

      {chartData.length === 0 ? (
        <div className="pie-empty-state">
          <div className="pie-empty-ring" aria-hidden="true">
            <span className="pie-empty-total">
              {formatCurrency(0, { masked: isPrivacyMode })}
            </span>
          </div>
          <div className="pie-empty-text-col">
            <p className="pie-empty-copy">
              {hasActiveFilter && normalizedAll.length > 0
                ? 'All categories with spend are excluded.'
                : 'No categorized expenses for this period yet.'}
            </p>
            {excludedCount > 0 && onResetFilter && (
              <button
                type="button"
                className="pie-empty-reset-btn"
                onClick={onResetFilter}
              >
                <RotateCcw size={12} aria-hidden="true" />
                <span>Show All</span>
              </button>
            )}
          </div>
        </div>
      ) : (
        <div className="pie-card-body">
          <div className="pie-donut-wrap">
            <div className="pie-center-kpi">
              <span className="pie-center-label" title={centerLabel}>
                {centerLabel}
              </span>
              <div className="pie-center-value">
                <AnimatedNumber
                  value={centerValue}
                  masked={isPrivacyMode}
                  compact={centerValue >= 100000}
                />
              </div>
              <span
                className={`pie-center-sub ${focusedItem ? 'is-focused' : ''}`}
                style={focusedItem ? { color: focusedItem.color } : undefined}
              >
                {centerSubtext}
              </span>
            </div>

            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={chartData}
                  cx="50%"
                  cy="50%"
                  innerRadius={56}
                  outerRadius={80}
                  cornerRadius={chartData.length > 1 ? 10 : 0}
                  paddingAngle={chartData.length > 1 ? 5 : 0}
                  dataKey="value"
                  stroke="none"
                  animationDuration={650}
                  onMouseEnter={(_, idx) => setHoveredIdx(idx)}
                  onMouseLeave={() => setHoveredIdx(null)}
                  onClick={(_, idx) => handleToggleSelect(idx)}
                >
                  {chartData.map((entry, idx) => (
                    <Cell
                      key={entry.id || idx}
                      fill={entry.color}
                      opacity={
                        activeIdx === null || activeIdx === idx ? 1 : 0.35
                      }
                      style={{ transition: 'opacity 160ms ease', cursor: 'pointer' }}
                    />
                  ))}
                </Pie>
              </PieChart>
            </ResponsiveContainer>
          </div>

          <ul className="pie-legend-list" aria-label="Category breakdown legend">
            {chartData.map((entry, idx) => (
              <li
                key={entry.id || idx}
                role="button"
                tabIndex={0}
                aria-pressed={safeSelectedIdx === idx}
                className={`pie-legend-row ${activeIdx === idx ? 'is-focused' : ''} ${
                  safeSelectedIdx === idx ? 'is-selected' : ''
                }`}
                onMouseEnter={() => setHoveredIdx(idx)}
                onMouseLeave={() => setHoveredIdx(null)}
                onClick={() => handleToggleSelect(idx)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    handleToggleSelect(idx);
                  }
                }}
              >
                <div className="pie-legend-left">
                  <span
                    className="pie-legend-dot"
                    style={{ backgroundColor: entry.color }}
                  />
                  <span className="pie-legend-name">{entry.name}</span>
                </div>
                <div className="pie-legend-right">
                  <span className="pie-legend-amount">
                    {formatCurrency(entry.value, { masked: isPrivacyMode })}
                  </span>
                  <span className="pie-legend-pct">{entry.sharePct}%</span>
                  {typeof onToggleExcludeCategory === 'function' && (
                    <button
                      type="button"
                      className="pie-legend-hide-btn"
                      aria-label={`Hide ${entry.name} from breakdown`}
                      title={`Hide ${entry.name}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleExcludeCategory(entry.id);
                      }}
                      onKeyDown={(e) => e.stopPropagation()}
                    >
                      <EyeOff size={12} aria-hidden="true" />
                    </button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}
