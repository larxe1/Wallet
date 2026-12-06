import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { isSchemaMissingError, V2_5_MIGRATION_REQUIRED_ERROR } from '../utils/budgetMath';

const V25_BILLING_FIELDS = [
  'statement_cutoff_day',
  'due_days_after_cutoff',
  'payment_due_day',
  'statement_due_overrides',
];

function stripV25PaymentMethodFields(payload) {
  const {
    statement_cutoff_day: _sc,
    due_days_after_cutoff: _dd,
    payment_due_day: _pd,
    statement_due_overrides: _so,
    ...rest
  } = payload || {};
  return rest;
}

function hasActiveV25BillingValues(payload) {
  if (!payload || typeof payload !== 'object') return false;
  if (payload.statement_cutoff_day != null && payload.statement_cutoff_day !== '') return true;
  if (payload.due_days_after_cutoff != null && payload.due_days_after_cutoff !== '') return true;
  if (payload.payment_due_day != null && payload.payment_due_day !== '') return true;
  if (
    payload.statement_due_overrides &&
    typeof payload.statement_due_overrides === 'object' &&
    Object.keys(payload.statement_due_overrides).length > 0
  ) {
    return true;
  }
  return false;
}

function hasAnyV25BillingKey(payload) {
  return Boolean(payload && V25_BILLING_FIELDS.some((key) => key in payload));
}

function normalizePaymentMethodPayload(input) {
  const payload = { ...(input || {}) };
  if ('statement_cutoff_day' in payload) {
    payload.statement_cutoff_day =
      payload.statement_cutoff_day === '' || payload.statement_cutoff_day === null
        ? null
        : Number(payload.statement_cutoff_day);
  }
  if ('due_days_after_cutoff' in payload) {
    payload.due_days_after_cutoff =
      payload.due_days_after_cutoff === '' || payload.due_days_after_cutoff === null
        ? null
        : Number(payload.due_days_after_cutoff);
  }
  if ('payment_due_day' in payload) {
    payload.payment_due_day =
      payload.payment_due_day === '' || payload.payment_due_day === null
        ? null
        : Number(payload.payment_due_day);
  }
  if ('statement_due_overrides' in payload) {
    payload.statement_due_overrides =
      payload.statement_due_overrides && typeof payload.statement_due_overrides === 'object'
        ? payload.statement_due_overrides
        : {};
  }
  return payload;
}

export const usePaymentMethods = () => {
  const { user } = useAuth();
  const [data, setData] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const fetchPaymentMethods = useCallback(async () => {
    if (!user) return;
    setLoading(true);
    setError(null);
    try {
      const { data: pms, error: err } = await supabase
        .from('payment_methods')
        .select('*')
        .eq('user_id', user.id)
        .order('sort_order', { ascending: true })
        .order('id', { ascending: true });

      if (err) throw err;
      setData(pms || []);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }, [user]);

  useEffect(() => {
    fetchPaymentMethods();
  }, [fetchPaymentMethods]);

  const addPaymentMethod = async (pm) => {
    if (!user) return { data: null, error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const payload = {
        ...normalizePaymentMethodPayload(pm),
        user_id: user.id,
      };
      let { data: newPm, error: err } = await supabase
        .from('payment_methods')
        .insert([payload])
        .select()
        .single();

      if (err && isSchemaMissingError(err) && hasAnyV25BillingKey(payload)) {
        if (hasActiveV25BillingValues(payload)) {
          throw new Error(V2_5_MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('payment_methods')
          .insert([stripV25PaymentMethodFields(payload)])
          .select()
          .single();
        newPm = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      setData((prev) => [...prev, newPm]);
      return { data: newPm, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? V2_5_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const updatePaymentMethod = async (id, updates) => {
    if (!user) return { data: null, error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const payload = normalizePaymentMethodPayload(updates);
      let { data: updated, error: err } = await supabase
        .from('payment_methods')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select()
        .single();

      if (err && isSchemaMissingError(err) && hasAnyV25BillingKey(payload)) {
        if (hasActiveV25BillingValues(payload)) {
          throw new Error(V2_5_MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('payment_methods')
          .update(stripV25PaymentMethodFields(payload))
          .eq('id', id)
          .eq('user_id', user.id)
          .select()
          .single();
        updated = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      setData((prev) => prev.map((p) => (p.id === id ? updated : p)));
      return { data: updated, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? V2_5_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deletePaymentMethod = async (id) => {
    if (!user) return { error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('payment_methods')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setData((prev) => prev.filter((p) => p.id !== id));
      return { error: null };
    } catch (err) {
      setError(err.message);
      return { error: err.message };
    } finally {
      setLoading(false);
    }
  };

  const updatePaymentMethodOrder = async (orderedIds) => {
    // Functional optimistic local update (prevents stale closure overwrites)
    setData((prev) => {
      const byId = new Map(prev.map((p) => [p.id, p]));
      const next = [];
      for (const id of orderedIds) {
        const pm = byId.get(id);
        if (pm) next.push(pm);
      }
      return next;
    });

    setLoading(true);
    setError(null);
    try {
      const updatePromises = orderedIds.map((id, index) =>
        supabase
          .from('payment_methods')
          .update({ sort_order: index + 1 })
          .eq('id', id)
          .eq('user_id', user.id),
      );

      await Promise.all(updatePromises);
      await fetchPaymentMethods();
      return { error: null };
    } catch (err) {
      setError(err.message);
      return { error: err.message };
    } finally {
      setLoading(false);
    }
  };

  const getPaymentMethodUsageCount = useCallback(
    async (id) => {
      if (!user || !id) {
        return { expensesCount: 0, recurringCount: 0, totalCount: 0, error: null };
      }
      try {
        const [expRes, recRes] = await Promise.all([
          supabase
            .from('expenses')
            .select('id', { count: 'exact', head: true })
            .eq('user_id', user.id)
            .eq('payment_method_id', id),
          supabase
            .from('recurring_transactions')
            .select('id', { count: 'exact', head: true })
            .eq('user_id', user.id)
            .eq('payment_method_id', id),
        ]);

        if (expRes.error) throw expRes.error;
        if (recRes.error) throw recRes.error;

        const expensesCount = Number(expRes.count || 0);
        const recurringCount = Number(recRes.count || 0);
        return {
          expensesCount,
          recurringCount,
          totalCount: expensesCount + recurringCount,
          error: null,
        };
      } catch (err) {
        return { expensesCount: 0, recurringCount: 0, totalCount: 0, error: err.message };
      }
    },
    [user],
  );

  return {
    data,
    paymentMethods: data,
    loading,
    error,
    fetchPaymentMethods,
    addPaymentMethod,
    updatePaymentMethod,
    deletePaymentMethod,
    updatePaymentMethodOrder,
    getPaymentMethodUsageCount,
  };
};
