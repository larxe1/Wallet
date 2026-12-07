import { useEffect, useRef } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  addDaysYmd,
  daysInMonth,
  formatYmd,
  isSchemaMissingError,
  parseYmd,
  resolveRecurringExpenseClass,
  todayLocalYmd,
} from '../utils/budgetMath';

function isUniqueViolationError(err) {
  if (!err) return false;
  return String(err.code || '') === '23505';
}

export const useAutoPost = () => {
  const { user } = useAuth();
  const hasRun = useRef(false);

  useEffect(() => {
    if (!user || hasRun.current) return;
    hasRun.current = true;

    const checkAndPost = async () => {
      try {
        const todayYmd = todayLocalYmd();
        const today = parseYmd(todayYmd);
        if (!today) return;

        const maxDay = daysInMonth(today.year, today.month);
        const monthStart = formatYmd(today.year, today.month, 1);
        const monthEnd = formatYmd(today.year, today.month, maxDay);

        // Fetch active recurring rules + existing current-month rows for strict recurring_id deduplication
        const [recRes, expRes, incRes] = await Promise.all([
          supabase
            .from('recurring_transactions')
            .select('*, categories(name, icon)')
            .eq('user_id', user.id)
            .eq('is_active', true),
          supabase
            .from('expenses')
            .select('id, recurring_id, expense_date')
            .eq('user_id', user.id)
            .gte('expense_date', monthStart)
            .lte('expense_date', monthEnd),
          supabase
            .from('income')
            .select('id, recurring_id, income_date')
            .eq('user_id', user.id)
            .gte('income_date', monthStart)
            .lte('income_date', monthEnd),
        ]);

        if (recRes.error || !recRes.data) return;

        // If income.recurring_id does not exist yet pre-migration, fall back gracefully without crashing
        let existingIncomeRows = incRes.data || [];
        if (incRes.error && isSchemaMissingError(incRes.error)) {
          existingIncomeRows = [];
        }
        const existingExpenseRows = expRes.data || [];

        const postedExpenseMonths = new Set(
          existingExpenseRows.filter((e) => e.recurring_id).map((e) => e.recurring_id),
        );
        const postedExpenseDates = new Set(
          existingExpenseRows
            .filter((e) => e.recurring_id)
            .map((e) => `${e.recurring_id}|${String(e.expense_date || '').slice(0, 10)}`),
        );
        const postedIncomeMonths = new Set(
          existingIncomeRows.filter((i) => i.recurring_id).map((i) => i.recurring_id),
        );
        const postedIncomeDates = new Set(
          existingIncomeRows
            .filter((i) => i.recurring_id)
            .map((i) => `${i.recurring_id}|${String(i.income_date || '').slice(0, 10)}`),
        );

        const postTransaction = async (item, postDateStr) => {
          const isIncome = String(item.type || 'expense').toLowerCase() === 'income';
          if (isIncome) {
            const payload = {
              user_id: user.id,
              amount: item.amount,
              description: item.description || 'Recurring Income',
              wallet_id: item.wallet_id,
              income_date: postDateStr,
              recurring_id: item.id,
              budget_allocation: 'budget',
            };
            const { error } = await supabase.from('income').insert([payload]);
            if (error && isUniqueViolationError(error)) {
              return { skippedDuplicate: true };
            }
            if (error && isSchemaMissingError(error)) {
              const {
                recurring_id: _omittedRec,
                budget_allocation: _omittedAlloc,
                ...legacyPayload
              } = payload;
              const { error: retryErr } = await supabase.from('income').insert([legacyPayload]);
              if (retryErr && isUniqueViolationError(retryErr)) {
                return { skippedDuplicate: true };
              }
              if (retryErr) throw retryErr;
            } else if (error) {
              throw error;
            }
          } else {
            const payload = {
              user_id: user.id,
              amount: item.amount,
              description: item.description || 'Recurring Expense',
              wallet_id: item.wallet_id,
              category_id: item.category_id,
              payment_method_id: item.payment_method_id,
              expense_date: postDateStr,
              is_recurring: true,
              recurring_id: item.id,
              expense_class: resolveRecurringExpenseClass(item),
            };
            const { error } = await supabase.from('expenses').insert([payload]);
            if (error && isUniqueViolationError(error)) {
              return { skippedDuplicate: true };
            }
            if (error && isSchemaMissingError(error)) {
              const { expense_class: _omitted, ...legacyPayload } = payload;
              const { error: retryErr } = await supabase.from('expenses').insert([legacyPayload]);
              if (retryErr && isUniqueViolationError(retryErr)) {
                return { skippedDuplicate: true };
              }
              if (retryErr) throw retryErr;
            } else if (error) {
              throw error;
            }
          }
          return { skippedDuplicate: false };
        };

        for (const item of recRes.data) {
          const freq = String(item.frequency_type || 'monthly').toLowerCase();
          if (freq === 'flexible_monthly' || item.is_variable_bill === true) {
            continue;
          }

          const isIncome = String(item.type || 'expense').toLowerCase() === 'income';
          const end = parseYmd(item.end_date);
          const endStr = end ? formatYmd(end.year, end.month, end.day) : null;
          const lastPosted = parseYmd(item.last_posted_date);
          const alreadyMarkedThisMonth =
            lastPosted !== null &&
            lastPosted.year === today.year &&
            lastPosted.month === today.month;

          if (freq === 'monthly' || freq === 'semi_annual' || freq === 'annual') {
            if (alreadyMarkedThisMonth) continue;

            if (freq === 'semi_annual' || freq === 'annual') {
              const stepMonths = freq === 'semi_annual' ? 6 : 12;
              const anchor = parseYmd(item.start_date);
              if (!anchor) continue;
              const monthsDiff = (today.year - anchor.year) * 12 + (today.month - anchor.month);
              if (monthsDiff < 0 || monthsDiff % stepMonths !== 0) continue;
            }

            const anchorDay = parseYmd(item.start_date)?.day || 1;
            const desiredDay = Math.max(1, Number(item.day_of_month || anchorDay));
            const clampedDay = item.end_of_month ? maxDay : Math.min(desiredDay, maxDay);
            const dueYmd = formatYmd(today.year, today.month, clampedDay);

            if (freq === 'monthly') {
              const start = parseYmd(item.start_date);
              if (start) {
                const startStr = formatYmd(start.year, start.month, start.day);
                if (dueYmd < startStr) continue;
              }
            }

            if (endStr && dueYmd > endStr) continue;

            // Clamp BEFORE checking dueDate <= today
            if (dueYmd > todayYmd) continue;

            // Strict deduplication by recurring_id in target month
            const alreadyInTable = isIncome
              ? postedIncomeMonths.has(item.id)
              : postedExpenseMonths.has(item.id);
            if (alreadyInTable) {
              await supabase
                .from('recurring_transactions')
                .update({ last_posted_date: dueYmd })
                .eq('id', item.id)
                .eq('user_id', user.id);
              continue;
            }

            await postTransaction(item, dueYmd);
            if (isIncome) {
              postedIncomeMonths.add(item.id);
            } else {
              postedExpenseMonths.add(item.id);
            }
            await supabase
              .from('recurring_transactions')
              .update({ last_posted_date: dueYmd })
              .eq('id', item.id)
              .eq('user_id', user.id);
          } else if (freq === 'interval') {
            const start = parseYmd(item.start_date);
            const intervalDays = Number(item.interval_days || 0);
            if (!start || intervalDays <= 0) continue;

            let cursor = lastPosted
              ? addDaysYmd(formatYmd(lastPosted.year, lastPosted.month, lastPosted.day), intervalDays)
              : formatYmd(start.year, start.month, start.day);

            let lastPostedStr = null;
            let safety = 0;
            const maxCursorYmd = endStr && endStr < todayYmd ? endStr : todayYmd;
            while (cursor <= maxCursorYmd && safety < 500) {
              const dedupKey = `${item.id}|${cursor}`;
              const alreadyExists = isIncome
                ? postedIncomeDates.has(dedupKey)
                : postedExpenseDates.has(dedupKey);

              if (!alreadyExists) {
                await postTransaction(item, cursor);
                if (isIncome) {
                  postedIncomeDates.add(dedupKey);
                } else {
                  postedExpenseDates.add(dedupKey);
                }
              }
              lastPostedStr = cursor;
              cursor = addDaysYmd(cursor, intervalDays);
              safety++;
            }

            if (lastPostedStr) {
              await supabase
                .from('recurring_transactions')
                .update({ last_posted_date: lastPostedStr })
                .eq('id', item.id)
                .eq('user_id', user.id);
            }
          }
        }
      } catch (err) {
        console.error('Error auto-posting recurring transactions:', err);
      }
    };

    checkAndPost();
  }, [user]);
};
