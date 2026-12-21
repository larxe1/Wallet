import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  computeNextRecurringDate,
  isSchemaMissingError,
  MIGRATION_REQUIRED_ERROR,
  resolveRecurringExpenseClass,
  todayLocalYmd,
  V2_7_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';
import {
  claimKeywordUsageRecord,
  notifyKeywordUsageRecorded,
} from '../utils/smartCategories';

const RECURRING_SELECT = `
  *,
  wallets(name, color),
  categories(name, icon),
  payment_methods(label, type)
`;

const V2_FREQUENCIES = new Set(['flexible_monthly', 'semi_annual', 'annual']);

function normalizeRecurringRow(row) {
  if (!row) return row;
  return {
    ...row,
    expense_class: resolveRecurringExpenseClass(row),
    end_of_month: Boolean(row.end_of_month),
    is_variable_bill: Boolean(row.is_variable_bill),
    spillover_wants_pct: row.spillover_wants_pct != null ? Number(row.spillover_wants_pct) : 50,
    end_date: row.end_date ?? null,
  };
}

function usesV2RecurringFeature(payload) {
  const freq = String(payload?.frequency_type || 'monthly').toLowerCase();
  if (V2_FREQUENCIES.has(freq)) return true;
  if (payload?.end_of_month === true) return true;
  if (payload?.is_variable_bill === true) return true;
  if (payload?.spillover_wants_pct != null && Number(payload.spillover_wants_pct) !== 50) return true;
  return false;
}

function stripEndDateField(payload) {
  const { end_date: _ed, ...rest } = payload;
  return rest;
}

function stripV2RecurringFields(payload) {
  const {
    expense_class: _ec,
    end_of_month: _eom,
    is_variable_bill: _vb,
    spillover_wants_pct: _sp,
    end_date: _ed,
    ...legacy
  } = payload;
  return legacy;
}

async function runRecurringWriteWithFallback(payload, execFn) {
  let current = payload;
  let res = await execFn(current);

  if (res.error && isSchemaMissingError(res.error) && 'end_date' in current) {
    if (current.end_date) {
      throw new Error(V2_7_MIGRATION_REQUIRED_ERROR);
    }
    current = stripEndDateField(current);
    res = await execFn(current);
  }

  if (res.error && isSchemaMissingError(res.error)) {
    if (usesV2RecurringFeature(current)) {
      throw new Error(MIGRATION_REQUIRED_ERROR);
    }
    res = await execFn(stripV2RecurringFields(current));
  }

  return res;
}

export const useRecurring = () => {
  const { user } = useAuth();
  const [data, setData] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const fetchRecurring = useCallback(
    async ({ silent = false } = {}) => {
      if (!user) return;
      if (!silent) setLoading(true);
      setError(null);
      try {
        const { data: recurring, error: err } = await supabase
          .from('recurring_transactions')
          .select(RECURRING_SELECT)
          .eq('user_id', user.id)
          .order('day_of_month', { ascending: true });

        if (err) throw err;
        setData((recurring || []).map(normalizeRecurringRow));
      } catch (err) {
        setError(err.message);
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [user],
  );

  useEffect(() => {
    fetchRecurring();
  }, [fetchRecurring]);

  useEffect(() => {
    if (!user) return undefined;
    const handleRefresh = () => {
      fetchRecurring({ silent: true });
    };
    window.addEventListener('moneytracker:refresh-data', handleRefresh);
    return () => window.removeEventListener('moneytracker:refresh-data', handleRefresh);
  }, [user, fetchRecurring]);

  const addRecurring = async (recurring) => {
    setLoading(true);
    setError(null);
    try {
      const payload = {
        ...recurring,
        end_date: recurring?.end_date || null,
        user_id: user.id,
      };
      const { data: newRec, error: err } = await runRecurringWriteWithFallback(payload, (p) =>
        supabase.from('recurring_transactions').insert([p]).select(RECURRING_SELECT).single(),
      );

      if (err) throw err;
      const normalized = normalizeRecurringRow(newRec);
      setData((prev) => [...prev, normalized]);
      return { data: normalized, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const updateRecurring = async (id, updates) => {
    setLoading(true);
    setError(null);
    try {
      const payload = { ...updates };
      if ('end_date' in payload) {
        payload.end_date = payload.end_date || null;
      }
      const { data: updated, error: err } = await runRecurringWriteWithFallback(payload, (p) =>
        supabase
          .from('recurring_transactions')
          .update(p)
          .eq('id', id)
          .eq('user_id', user.id)
          .select(RECURRING_SELECT)
          .single(),
      );

      if (err) throw err;
      const normalized = normalizeRecurringRow(updated);
      setData((prev) => prev.map((r) => (r.id === id ? normalized : r)));
      return { data: normalized, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteRecurring = async (id) => {
    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('recurring_transactions')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setData((prev) => prev.filter((r) => r.id !== id));
      return { error: null };
    } catch (err) {
      setError(err.message);
      return { error: err.message };
    } finally {
      setLoading(false);
    }
  };

  const toggleActive = async (id, isActive) => {
    return updateRecurring(id, { is_active: isActive });
  };

  const markRecurringPaid = async (
    rule,
    { paidDate, amount, paymentMethodId, occurrenceDate, budgetAllocation } = {},
  ) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!rule || !rule.id) return { data: null, error: 'Recurring rule is required.' };

    const paidDateYmd = paidDate ? String(paidDate).slice(0, 10) : todayLocalYmd();
    const occDateYmd = occurrenceDate
      ? String(occurrenceDate).slice(0, 10)
      : computeNextRecurringDate(rule, paidDateYmd) || paidDateYmd;
    const parsedAmount =
      amount !== undefined && amount !== null && amount !== ''
        ? Number(amount)
        : Number(rule.amount);

    if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
      const msg = 'Payment amount must be greater than zero.';
      setError(msg);
      return { data: null, error: msg };
    }

    const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
    setLoading(true);
    setError(null);

    try {
      let insertedRow = null;
      let insertErr = null;

      if (isIncome) {
        const payload = {
          user_id: user.id,
          wallet_id: rule.wallet_id,
          amount: parsedAmount,
          description: rule.description || 'Recurring Income',
          income_date: paidDateYmd,
          recurring_id: rule.id,
          recurring_occurrence_date: occDateYmd,
          budget_allocation: budgetAllocation || 'budget',
        };
        let res = await supabase.from('income').insert([payload]).select('*').single();
        if (res.error && isSchemaMissingError(res.error)) {
          const { recurring_occurrence_date: _omitOcc, ...withoutOcc } = payload;
          res = await supabase.from('income').insert([withoutOcc]).select('*').single();
          if (res.error && isSchemaMissingError(res.error)) {
            const {
              recurring_id: _omitRec,
              budget_allocation: _omitAlloc,
              ...legacyPayload
            } = withoutOcc;
            res = await supabase.from('income').insert([legacyPayload]).select('*').single();
          }
        }
        insertedRow = res.data;
        insertErr = res.error;
      } else {
        const payload = {
          user_id: user.id,
          wallet_id: rule.wallet_id,
          category_id: rule.category_id || null,
          payment_method_id:
            paymentMethodId !== undefined ? paymentMethodId || null : rule.payment_method_id || null,
          amount: parsedAmount,
          description: rule.description || 'Recurring Expense',
          expense_date: paidDateYmd,
          is_recurring: true,
          recurring_id: rule.id,
          recurring_occurrence_date: occDateYmd,
          expense_class: resolveRecurringExpenseClass(rule),
          variable_bill_id: rule.is_variable_bill ? rule.id : null,
        };
        let res = await supabase.from('expenses').insert([payload]).select('*').single();
        if (res.error && isSchemaMissingError(res.error)) {
          const { recurring_occurrence_date: _omitOcc, ...withoutOcc } = payload;
          res = await supabase.from('expenses').insert([withoutOcc]).select('*').single();
          if (res.error && isSchemaMissingError(res.error)) {
            const {
              expense_class: _omitClass,
              variable_bill_id: _omitVar,
              ...legacyPayload
            } = withoutOcc;
            res = await supabase.from('expenses').insert([legacyPayload]).select('*').single();
          }
        }
        insertedRow = res.data;
        insertErr = res.error;
      }

      if (insertErr) {
        if (String(insertErr.code || '') === '23505') {
          const dupMsg = isIncome
            ? 'This recurring income was already recorded on that date. Pick another date or edit the existing entry.'
            : 'This recurring bill was already marked paid on that date. Pick another date or edit the existing entry.';
          setError(dupMsg);
          return { data: null, error: dupMsg };
        }
        throw insertErr;
      }

      if (!isIncome && insertedRow?.description && insertedRow?.category_id && user?.id) {
        if (claimKeywordUsageRecord(user.id, insertedRow.description, insertedRow.category_id)) {
          notifyKeywordUsageRecorded(user.id, insertedRow.description, insertedRow.category_id);
          Promise.resolve(
            supabase.rpc('record_category_keyword_usage', {
              p_description: insertedRow.description,
              p_category_id: insertedRow.category_id,
            }),
          )
            .then(() => {})
            .catch(() => {});
        }
      }

      let updatedRule = rule;
      const prevLastPosted = rule.last_posted_date ? String(rule.last_posted_date).slice(0, 10) : null;
      if (!prevLastPosted || occDateYmd > prevLastPosted) {
        const { data: updated, error: updateErr } = await supabase
          .from('recurring_transactions')
          .update({ last_posted_date: occDateYmd })
          .eq('id', rule.id)
          .eq('user_id', user.id)
          .select(RECURRING_SELECT)
          .single();

        if (updateErr) throw updateErr;
        updatedRule = normalizeRecurringRow(updated);
        setData((prev) => prev.map((r) => (r.id === rule.id ? updatedRule : r)));
      }

      return {
        data: {
          transaction: insertedRow,
          rule: updatedRule,
          occurrenceDate: occDateYmd,
          paidDate: paidDateYmd,
        },
        error: null,
      };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  return {
    data,
    recurring: data,
    loading,
    error,
    fetchRecurring,
    addRecurring,
    updateRecurring,
    deleteRecurring,
    toggleActive,
    toggleRecurringStatus: toggleActive,
    markRecurringPaid,
  };
};
