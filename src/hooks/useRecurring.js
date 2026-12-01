import { useState, useEffect } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  isSchemaMissingError,
  MIGRATION_REQUIRED_ERROR,
  resolveRecurringExpenseClass,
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

function stripV2RecurringFields(payload) {
  const {
    expense_class: _ec,
    end_of_month: _eom,
    is_variable_bill: _vb,
    spillover_wants_pct: _sp,
    ...legacy
  } = payload;
  return legacy;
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
      const payload = { ...recurring, user_id: user.id };
      let { data: newRec, error: err } = await supabase
        .from('recurring_transactions')
        .insert([payload])
        .select(RECURRING_SELECT)
        .single();

      if (err && isSchemaMissingError(err)) {
        if (usesV2RecurringFeature(payload)) {
          throw new Error(MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('recurring_transactions')
          .insert([stripV2RecurringFields(payload)])
          .select(RECURRING_SELECT)
          .single();
        newRec = retry.data;
        err = retry.error;
      }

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
      let { data: updated, error: err } = await supabase
        .from('recurring_transactions')
        .update(updates)
        .eq('id', id)
        .eq('user_id', user.id)
        .select(RECURRING_SELECT)
        .single();

      if (err && isSchemaMissingError(err)) {
        if (usesV2RecurringFeature(updates)) {
          throw new Error(MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('recurring_transactions')
          .update(stripV2RecurringFields(updates))
          .eq('id', id)
          .eq('user_id', user.id)
          .select(RECURRING_SELECT)
          .single();
        updated = retry.data;
        err = retry.error;
      }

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
