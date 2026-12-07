import { useState, useEffect } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  isSchemaMissingError,
  MIGRATION_REQUIRED_ERROR,
  resolveRecurringExpenseClass,
  V2_7_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';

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

  const fetchRecurring = async () => {
    if (!user) return;
    setLoading(true);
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
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchRecurring();
  }, [user]);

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
  };
};
