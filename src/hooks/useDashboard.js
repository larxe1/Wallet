import { useState, useCallback, useEffect, useRef } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { format, subMonths } from 'date-fns';
import {
  computeCashOnHand,
  daysInMonth,
  formatYmd,
  fromCents,
  parseYmd,
  toCents,
  todayLocalYmd,
} from '../utils/budgetMath';
import { fetchAllPages } from '../utils/supabasePagination';

export const useDashboard = () => {
  const { user } = useAuth();
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const lastArgsRef = useRef(null);

  const fetchDashboardData = useCallback(
    async (month, year, timeframe = 'monthly', { silent = false } = {}) => {
      if (!user) return;
      lastArgsRef.current = { month, year, timeframe };
      if (!silent) setLoading(true);
      setError(null);
      try {
        const month1Based = Math.min(12, Math.max(1, Number(month) + 1));
        const safeYear = Number(year);

        let periodStartYmd;
        let periodEndYmd;
        let anchorDate;
        if (timeframe === 'annual') {
          periodStartYmd = formatYmd(safeYear, 1, 1);
          periodEndYmd = formatYmd(safeYear, 12, 31);
          anchorDate = new Date(safeYear, 0, 1);
        } else {
          periodStartYmd = formatYmd(safeYear, month1Based, 1);
          periodEndYmd = formatYmd(safeYear, month1Based, daysInMonth(safeYear, month1Based));
          anchorDate = new Date(safeYear, month1Based - 1, 1);
        }

        // Parallel paginated fetch: wallets, expenses, income, and active recurring rules
        const [walletsRes, expensesRes, incomeRes, recurringRes] = await Promise.all([
          supabase
            .from('wallets')
            .select('id, name, color, sort_order')
            .eq('user_id', user.id)
            .order('sort_order', { ascending: true })
            .order('id', { ascending: true }),
          fetchAllPages(() =>
            supabase
              .from('expenses')
              .select(`
                *,
                categories(name, icon),
                wallets(name),
                payment_methods(label, type)
              `)
              .eq('user_id', user.id)
              .order('id', { ascending: true }),
          ),
          fetchAllPages(() =>
            supabase
              .from('income')
              .select('*')
              .eq('user_id', user.id)
              .order('id', { ascending: true }),
          ),
          fetchAllPages(() =>
            supabase
              .from('recurring_transactions')
              .select('*')
              .eq('user_id', user.id)
              .eq('is_active', true)
              .order('id', { ascending: true }),
          ),
        ]);

        if (walletsRes.error) throw walletsRes.error;
        if (expensesRes.error) throw expensesRes.error;
        if (incomeRes.error) throw incomeRes.error;

        const rawWallets = walletsRes.data || [];
        const allExpenses = (expensesRes.data || []).map((row) => ({
          ...row,
          use_emergency_fund: Boolean(row.use_emergency_fund),
        }));
        const allIncome = incomeRes.data || [];
        const allRecurring = recurringRes.error ? [] : recurringRes.data || [];

        // Build trend windows
        const trendWindows = [];
        if (timeframe === 'annual') {
          for (let m = 0; m < 12; m++) {
            const d = new Date(safeYear, m, 1);
            trendWindows.push({
              label: format(d, 'MMM'),
              year: safeYear,
              month: m + 1,
            });
          }
        } else {
          for (let i = 5; i >= 0; i--) {
            const d = subMonths(anchorDate, i);
            trendWindows.push({
              label: format(d, 'MMM'),
              year: d.getFullYear(),
              month: d.getMonth() + 1,
            });
          }
        }

        // Build averages window
        let avgStartYmd;
        let avgEndExclusiveYmd;
        let avgDivisor;
        if (timeframe === 'annual') {
          avgStartYmd = periodStartYmd;
          avgEndExclusiveYmd = formatYmd(safeYear + 1, 1, 1);
          avgDivisor = 12;
        } else {
          const threeMonthsAgo = subMonths(anchorDate, 3);
          avgStartYmd = formatYmd(threeMonthsAgo.getFullYear(), threeMonthsAgo.getMonth() + 1, 1);
          avgEndExclusiveYmd = periodStartYmd;
          avgDivisor = 3;
        }

        const todayYmd = todayLocalYmd();

        const byWallet = {};
        rawWallets.forEach((w) => {
          byWallet[w.id] = {
            wallet: w,
            expenses: [],
            trendData: trendWindows.map((tw) => ({ label: tw.label, total: 0 })),
            averages: [],
            totalIncome: 0,
            totalExpenses: 0,
            periodIncome: 0,
            periodExpenses: 0,
            periodNet: 0,
            todaySpent: 0,
            _catMap: {},
            _avgMap: {},
          };
        });

        // Aggregate income (all-time + period)
        for (const inc of allIncome) {
          const bucket = byWallet[inc.wallet_id];
          if (!bucket) continue;
          const amt = Number(inc.amount) || 0;
          bucket.totalIncome += amt;
          const dStr = String(inc.income_date || '').slice(0, 10);
          if (dStr >= periodStartYmd && dStr <= periodEndYmd) {
            bucket.periodIncome += amt;
          }
        }

        // Aggregate expenses (all-time, period, category breakdown, trend, averages, today)
        for (const exp of allExpenses) {
          const bucket = byWallet[exp.wallet_id];
          if (!bucket) continue;
          const amt = Number(exp.amount) || 0;
          const dStr = String(exp.expense_date || '').slice(0, 10);
          const parsed = parseYmd(dStr);

          bucket.totalExpenses += amt;

          if (dStr === todayYmd) {
            bucket.todaySpent += amt;
          }

          if (dStr >= periodStartYmd && dStr <= periodEndYmd) {
            bucket.periodExpenses += amt;
            const catKey = exp.category_id || '__unknown__';
            if (!bucket._catMap[catKey]) {
              bucket._catMap[catKey] = {
                category_id: exp.category_id,
                categoryName: exp.categories?.name || 'Unknown',
                name: exp.categories?.name || 'Unknown',
                categoryIcon: exp.categories?.icon || 'tag',
                icon: exp.categories?.icon || 'tag',
                totalAmount: 0,
                value: 0,
              };
            }
            bucket._catMap[catKey].totalAmount += amt;
            bucket._catMap[catKey].value += amt;
          }

          if (parsed) {
            for (let idx = 0; idx < trendWindows.length; idx++) {
              const tw = trendWindows[idx];
              if (parsed.year === tw.year && parsed.month === tw.month) {
                bucket.trendData[idx].total += amt;
                break;
              }
            }
          }

          if (dStr >= avgStartYmd && dStr < avgEndExclusiveYmd) {
            const catKey = exp.category_id || '__unknown__';
            if (!bucket._avgMap[catKey]) {
              bucket._avgMap[catKey] = {
                category_id: exp.category_id,
                category_name: exp.categories?.name || 'Unknown',
                amount: 0,
              };
            }
            bucket._avgMap[catKey].amount += amt / avgDivisor;
          }
        }

        const walletsData = Object.values(byWallet)
          .map((bucket) => {
            const expenses = Object.values(bucket._catMap).sort((a, b) => b.value - a.value);
            const averages = Object.values(bucket._avgMap)
              .sort((a, b) => b.amount - a.amount)
              .slice(0, 5);
            return {
              wallet: bucket.wallet,
              expenses,
              trendData: bucket.trendData,
              averages,
              totalIncome: bucket.totalIncome,
              totalExpenses: bucket.totalExpenses,
              periodIncome: bucket.periodIncome,
              periodExpenses: bucket.periodExpenses,
              periodNet: bucket.periodIncome - bucket.periodExpenses,
              todaySpent: bucket.todaySpent,
            };
          })
          .sort(
            (a, b) =>
              (a.wallet.sort_order ?? 0) - (b.wallet.sort_order ?? 0) ||
              a.wallet.name.localeCompare(b.wallet.name),
          );

        const allTotalIncome = fromCents(
          walletsData.reduce((s, w) => s + toCents(w.totalIncome), 0),
        );
        const allTotalExpenses = fromCents(
          walletsData.reduce((s, w) => s + toCents(w.totalExpenses), 0),
        );
        const periodIncome = fromCents(
          walletsData.reduce((s, w) => s + toCents(w.periodIncome), 0),
        );
        const periodExpenses = fromCents(
          walletsData.reduce((s, w) => s + toCents(w.periodExpenses), 0),
        );
        const todaySpent = fromCents(
          walletsData.reduce((s, w) => s + toCents(w.todaySpent), 0),
        );

        const now = new Date();
        const cashOnHand = computeCashOnHand({
          income: allIncome,
          expenses: allExpenses,
          recurringTransactions: allRecurring,
          selectedYear: safeYear,
          selectedMonth: month1Based,
          nowYear: now.getFullYear(),
          nowMonth: now.getMonth() + 1,
          visibleWalletIds: rawWallets.length > 0 ? rawWallets.map((w) => w.id) : null,
        });

        setData({
          walletsData,
          allExpenses,
          allIncome,
          allTotalIncome,
          allTotalExpenses,
          netBalance: fromCents(toCents(allTotalIncome) - toCents(allTotalExpenses)),
          periodIncome,
          periodExpenses,
          periodNet: fromCents(toCents(periodIncome) - toCents(periodExpenses)),
          todaySpent,
          cashOnHand,
        });
      } catch (err) {
        setError(err.message);
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [user],
  );

  useEffect(() => {
    if (!user) return undefined;
    const handleRefresh = () => {
      const last = lastArgsRef.current;
      if (last) {
        fetchDashboardData(last.month, last.year, last.timeframe, { silent: true });
      }
    };
    window.addEventListener('moneytracker:refresh-data', handleRefresh);
    return () => window.removeEventListener('moneytracker:refresh-data', handleRefresh);
  }, [user, fetchDashboardData]);

  return { fetchDashboardData, data, cashOnHand: data?.cashOnHand ?? null, loading, error };
};
