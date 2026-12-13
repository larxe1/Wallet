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

        // Fetch active recurring rules + existing rows for strict recurring_id & recurring_occurrence_date deduplication
        const fetchExistingRows = async (table, dateCol) => {
          const v28Res = await supabase
            .from(table)
            .select(`id, recurring_id, ${dateCol}, recurring_occurrence_date`)
            .eq('user_id', user.id)
            .not('recurring_id', 'is', null)
            .or(
              `and(${dateCol}.gte.${monthStart},${dateCol}.lte.${monthEnd}),and(recurring_occurrence_date.gte.${monthStart},recurring_occurrence_date.lte.${monthEnd})`,
            );
          if (!v28Res.error) return v28Res;
          if (!isSchemaMissingError(v28Res.error)) return v28Res;

          return supabase
            .from(table)
            .select(`id, recurring_id, ${dateCol}`)
            .eq('user_id', user.id)
            .gte(dateCol, monthStart)
            .lte(dateCol, monthEnd);
        };

        const [recRes, expRes, incRes] = await Promise.all([
          supabase
            .from('recurring_transactions')
            .select('*, categories(name, icon)')
            .eq('user_id', user.id)
            .eq('is_active', true),
          fetchExistingRows('expenses', 'expense_date'),
          fetchExistingRows('income', 'income_date'),
        ]);

        if (recRes.error || !recRes.data) return;

        // If income.recurring_id does not exist yet pre-migration, fall back gracefully without crashing
        let existingIncomeRows = incRes.data || [];
        if (incRes.error && isSchemaMissingError(incRes.error)) {
          existingIncomeRows = [];
        }
        const existingExpenseRows = expRes.data || [];

        const postedExpenseLegacyMonths = new Set(
          existingExpenseRows
            .filter((e) => e.recurring_id && !e.recurring_occurrence_date)
            .map((e) => e.recurring_id),
        );
        const postedExpenseOccDates = new Set(
          existingExpenseRows
            .filter((e) => e.recurring_id && e.recurring_occurrence_date)
            .map((e) => `${e.recurring_id}|${String(e.recurring_occurrence_date).slice(0, 10)}`),
        );
        const postedExpenseLegacyDates = new Set(
          existingExpenseRows
            .filter((e) => e.recurring_id && !e.recurring_occurrence_date)
            .map((e) => `${e.recurring_id}|${String(e.expense_date || '').slice(0, 10)}`),
        );
        const postedIncomeLegacyMonths = new Set(
          existingIncomeRows
            .filter((i) => i.recurring_id && !i.recurring_occurrence_date)
            .map((i) => i.recurring_id),
        );
        const postedIncomeOccDates = new Set(
          existingIncomeRows
            .filter((i) => i.recurring_id && i.recurring_occurrence_date)
            .map((i) => `${i.recurring_id}|${String(i.recurring_occurrence_date).slice(0, 10)}`),
        );
        const postedIncomeLegacyDates = new Set(
          existingIncomeRows
            .filter((i) => i.recurring_id && !i.recurring_occurrence_date)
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
              recurring_occurrence_date: postDateStr,
              budget_allocation: 'budget',
            };
            let { error } = await supabase.from('income').insert([payload]);
            if (error && isUniqueViolationError(error)) {
              return { skippedDuplicate: true };
            }
            if (error && isSchemaMissingError(error)) {
              const { recurring_occurrence_date: _omitOcc, ...withoutOcc } = payload;
              const retryNoOcc = await supabase.from('income').insert([withoutOcc]);
              error = retryNoOcc.error;
              if (error && isUniqueViolationError(error)) {
                return { skippedDuplicate: true };
              }
              if (error && isSchemaMissingError(error)) {
                const {
                  recurring_id: _omittedRec,
                  budget_allocation: _omittedAlloc,
                  ...legacyPayload
                } = withoutOcc;
                const { error: retryErr } = await supabase.from('income').insert([legacyPayload]);
                if (retryErr && isUniqueViolationError(retryErr)) {
                  return { skippedDuplicate: true };
                }
                if (retryErr) throw retryErr;
              } else if (error) {
                throw error;
              }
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
              recurring_occurrence_date: postDateStr,
              expense_class: resolveRecurringExpenseClass(item),
            };
            let { error } = await supabase.from('expenses').insert([payload]);
            if (error && isUniqueViolationError(error)) {
              return { skippedDuplicate: true };
            }
            if (error && isSchemaMissingError(error)) {
              const { recurring_occurrence_date: _omitOcc, ...withoutOcc } = payload;
              const retryNoOcc = await supabase.from('expenses').insert([withoutOcc]);
              error = retryNoOcc.error;
              if (error && isUniqueViolationError(error)) {
                return { skippedDuplicate: true };
              }
              if (error && isSchemaMissingError(error)) {
                const { expense_class: _omitted, ...legacyPayload } = withoutOcc;
                const { error: retryErr } = await supabase.from('expenses').insert([legacyPayload]);
                if (retryErr && isUniqueViolationError(retryErr)) {
                  return { skippedDuplicate: true };
                }
                if (retryErr) throw retryErr;
              } else if (error) {
                throw error;
              }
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
          const lastPostedYmd = lastPosted
            ? formatYmd(lastPosted.year, lastPosted.month, lastPosted.day)
            : null;

          if (freq === 'monthly' || freq === 'semi_annual' || freq === 'annual') {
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

            // Skip if already posted/paid early for this occurrence or a later one
            if (lastPostedYmd && lastPostedYmd >= dueYmd) continue;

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

            // Strict deduplication by recurring_occurrence_date OR legacy recurring_id in target month
            const occKey = `${item.id}|${dueYmd}`;
            const alreadyInTable = isIncome
              ? postedIncomeOccDates.has(occKey) || postedIncomeLegacyMonths.has(item.id)
              : postedExpenseOccDates.has(occKey) || postedExpenseLegacyMonths.has(item.id);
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
              postedIncomeOccDates.add(occKey);
            } else {
              postedExpenseOccDates.add(occKey);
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

            let cursor = lastPostedYmd
              ? addDaysYmd(lastPostedYmd, intervalDays)
              : formatYmd(start.year, start.month, start.day);

            let lastPostedStr = null;
            let safety = 0;
            const maxCursorYmd = endStr && endStr < todayYmd ? endStr : todayYmd;
            while (cursor <= maxCursorYmd && safety < 500) {
              const dedupKey = `${item.id}|${cursor}`;
              const alreadyExists = isIncome
                ? postedIncomeOccDates.has(dedupKey) || postedIncomeLegacyDates.has(dedupKey)
                : postedExpenseOccDates.has(dedupKey) || postedExpenseLegacyDates.has(dedupKey);

              if (!alreadyExists) {
                await postTransaction(item, cursor);
                if (isIncome) {
                  postedIncomeOccDates.add(dedupKey);
                } else {
                  postedExpenseOccDates.add(dedupKey);
                }
              }
              lastPostedStr = cursor;
              cursor = addDaysYmd(cursor, intervalDays);
              safety++;
            }

            if (lastPostedStr && (!lastPostedYmd || lastPostedStr > lastPostedYmd)) {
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
