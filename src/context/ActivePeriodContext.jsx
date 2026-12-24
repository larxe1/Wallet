import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { useInRouterContext, useSearchParams } from 'react-router-dom';
import { clampToLedgerStart } from '../utils/ledgerStart';

export const ACTIVE_PERIOD_STORAGE_KEY = 'mt_active_period_v1';

const ActivePeriodContext = createContext(null);

function normalizeMonthYear(month, year) {
  const m = Number(month);
  const y = Number(year);
  if (!Number.isInteger(m) || !Number.isInteger(y)) {
    const now = new Date();
    return clampToLedgerStart(now.getMonth(), now.getFullYear());
  }
  const normalizedDate = new Date(y, m, 1);
  return clampToLedgerStart(normalizedDate.getMonth(), normalizedDate.getFullYear());
}

function getTodayPeriod() {
  const now = new Date();
  return clampToLedgerStart(now.getMonth(), now.getFullYear());
}

function readStoredPeriod() {
  try {
    if (typeof window === 'undefined' || !window.sessionStorage) return null;
    const raw = window.sessionStorage.getItem(ACTIVE_PERIOD_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    const m = Number(parsed?.month);
    const y = Number(parsed?.year);
    if (!Number.isInteger(m) || m < 0 || m > 11 || !Number.isInteger(y)) {
      return null;
    }
    return clampToLedgerStart(m, y);
  } catch {
    return null;
  }
}

function writeStoredPeriod(month, year) {
  try {
    if (typeof window === 'undefined' || !window.sessionStorage) return;
    window.sessionStorage.setItem(
      ACTIVE_PERIOD_STORAGE_KEY,
      JSON.stringify({ month, year }),
    );
  } catch {
    // Ignore storage errors in private browsing or restricted contexts.
  }
}

function readUrlPeriod() {
  try {
    if (typeof window === 'undefined' || !window.location?.search) return null;
    const params = new URLSearchParams(window.location.search);
    const rawMonth = params.get('month');
    const rawYear = params.get('year');
    if (rawMonth === null || rawYear === null) return null;
    const m = Number(rawMonth);
    const y = Number(rawYear);
    if (!Number.isInteger(m) || m < 0 || m > 11 || !Number.isInteger(y)) {
      return null;
    }
    return clampToLedgerStart(m, y);
  } catch {
    return null;
  }
}

function RouterSearchParamSync({ onUrlPeriod }) {
  const [searchParams] = useSearchParams();
  const lastAppliedRef = useRef(null);

  const rawMonth = searchParams.get('month');
  const rawYear = searchParams.get('year');

  useEffect(() => {
    if (rawMonth === null || rawYear === null) {
      lastAppliedRef.current = null;
      return;
    }
    const m = Number(rawMonth);
    const y = Number(rawYear);
    if (!Number.isInteger(m) || m < 0 || m > 11 || !Number.isInteger(y)) {
      return;
    }
    const key = `${y}-${m}`;
    if (lastAppliedRef.current === key) return;
    lastAppliedRef.current = key;
    onUrlPeriod(m, y);
  }, [rawMonth, rawYear, onUrlPeriod]);

  return null;
}

export const ActivePeriodProvider = ({ children }) => {
  const inRouter = useInRouterContext();
  const [period, setPeriodState] = useState(() => {
    return readUrlPeriod() || readStoredPeriod() || getTodayPeriod();
  });

  const setPeriod = useCallback((month, year) => {
    const next = normalizeMonthYear(month, year);
    setPeriodState((prev) => {
      if (prev.month === next.month && prev.year === next.year) {
        return prev;
      }
      return next;
    });
    writeStoredPeriod(next.month, next.year);
  }, []);

  const resetToToday = useCallback(() => {
    const today = getTodayPeriod();
    setPeriodState(today);
    writeStoredPeriod(today.month, today.year);
  }, []);

  useEffect(() => {
    writeStoredPeriod(period.month, period.year);
  }, [period.month, period.year]);

  const today = getTodayPeriod();
  const isCurrentMonth =
    period.month === today.month && period.year === today.year;

  const value = useMemo(
    () => ({
      selectedMonth: period.month,
      selectedYear: period.year,
      setPeriod,
      resetToToday,
      isCurrentMonth,
    }),
    [period.month, period.year, setPeriod, resetToToday, isCurrentMonth],
  );

  return (
    <ActivePeriodContext.Provider value={value}>
      {inRouter ? <RouterSearchParamSync onUrlPeriod={setPeriod} /> : null}
      {children}
    </ActivePeriodContext.Provider>
  );
};

export const useActivePeriod = () => {
  const ctx = useContext(ActivePeriodContext);
  if (!ctx) {
    const today = getTodayPeriod();
    return {
      selectedMonth: today.month,
      selectedYear: today.year,
      setPeriod: () => {},
      resetToToday: () => {},
      isCurrentMonth: true,
    };
  }
  return ctx;
};
