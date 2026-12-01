import { useState, useEffect } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { format } from 'date-fns';
import {
  INCOME_ALLOCATIONS,
  isIncomeAllocationConstraintError,
  isSchemaMissingError,
  normalizeAllocationSplits,
  toCents,
  V2_3_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';

const INCOME_ALLOCATION_MIGRATION_ERROR = V2_3_MIGRATION_REQUIRED_ERROR;
const V2_1_INCOME_ALLOCATIONS = new Set(['exclude', 'budget', 'wants', 'emergency', 'sinking']);

const INCOME_SELECT = `
  *,
  wallets(name, color)
`;

function isIncomeMigrationError(err) {
  return isSchemaMissingError(err) || isIncomeAllocationConstraintError(err);
}

function normalizeIncomePayload(input, existingRow = null, isUpdate = false) {
  const payload = { ...input };
  const hasAllocChange =
    !isUpdate ||
    input.budget_allocation !== undefined ||
    input.allocation_splits !== undefined;

  if (!hasAllocChange) {
    return payload;
  }

  const rawAlloc = String(
    input.budget_allocation ?? existingRow?.budget_allocation ?? '',
  )
    .trim()
    .toLowerCase();
  const hasRecurring = Boolean(input.recurring_id ?? existingRow?.recurring_id);
  const alloc = INCOME_ALLOCATIONS.includes(rawAlloc)
    ? rawAlloc
    : hasRecurring
      ? 'budget'
      : 'exclude';

  payload.budget_allocation = alloc;

  if (alloc === 'split') {
    const rawSplits = input.allocation_splits ?? existingRow?.allocation_splits ?? {};
    const amountRef = input.amount !== undefined ? input.amount : existingRow?.amount;
    if (amountRef !== undefined && amountRef !== null) {
      const norm = normalizeAllocationSplits(rawSplits, toCents(amountRef));
      payload.allocation_splits = {
        wants: norm.wants,
        grocery: norm.grocery,
        emergency: norm.emergency,
        sinking: norm.sinking,
        sinking_fund_id: norm.sinking_fund_id,
        next_month: norm.next_month,
      };
    } else {
      const norm = normalizeAllocationSplits(rawSplits, Number.MAX_SAFE_INTEGER);
      payload.allocation_splits = {
        wants: norm.wants,
        grocery: norm.grocery,
        emergency: norm.emergency,
        sinking: norm.sinking,
        sinking_fund_id: norm.sinking_fund_id,
        next_month: norm.next_month,
      };
    }
    payload.sinking_fund_id = null;
  } else {
    payload.allocation_splits = null;
    if (alloc !== 'sinking') {
      payload.sinking_fund_id = null;
    }
  }

  return payload;
}

export const useIncome = (month, year) => {
  const { user } = useAuth();
  const [data, setData] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const fetchIncome = async (filters = {}) => {
    if (!user) return;
    setLoading(true);
    setError(null);
    try {
      let query = supabase
        .from('income')
        .select(INCOME_SELECT)
        .eq('user_id', user.id);

      if (filters.walletId) {
        query = query.eq('wallet_id', filters.walletId);
      }
      if (filters.startDate) {
        query = query.gte('income_date', filters.startDate);
      }
      if (filters.endDate) {
        query = query.lte('income_date', filters.endDate);
      }
      if (filters.year && filters.month) {
        const start = new Date(filters.year, filters.month - 1, 1);
        const end = new Date(filters.year, filters.month, 0);
        query = query
          .gte('income_date', format(start, 'yyyy-MM-dd'))
          .lte('income_date', format(end, 'yyyy-MM-dd'));
      }

      query = query.order('income_date', { ascending: false });

      const { data: income, error: err } = await query;

      if (err) throw err;
      setData(income || []);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (month !== undefined && year !== undefined) {
      fetchIncome({ month: month + 1, year }); // JS month is 0-indexed, Supabase uses 1-12 in this filter logic
    } else {
      fetchIncome();
    }
  }, [user, month, year]);

  const addIncome = async (income) => {
    setLoading(true);
    setError(null);
    try {
      const payload = normalizeIncomePayload({
        ...income,
        user_id: user.id,
        income_date: income.income_date || format(new Date(), 'yyyy-MM-dd'),
      });
      let { data: newInc, error: err } = await supabase
        .from('income')
        .insert([payload])
        .select(INCOME_SELECT)
        .single();

      if (
        err &&
        isSchemaMissingError(err) &&
        V2_1_INCOME_ALLOCATIONS.has(payload.budget_allocation) &&
        !payload.allocation_splits
      ) {
        const { allocation_splits: _omitSplits, ...v21Payload } = payload;
        const retryV21 = await supabase
          .from('income')
          .insert([v21Payload])
          .select(INCOME_SELECT)
          .single();
        newInc = retryV21.data;
        err = retryV21.error;

        if (
          err &&
          isSchemaMissingError(err) &&
          (!v21Payload.budget_allocation || v21Payload.budget_allocation === 'exclude') &&
          !v21Payload.sinking_fund_id
        ) {
          const {
            budget_allocation: _omitAlloc,
            sinking_fund_id: _omitFund,
            ...legacyPayload
          } = v21Payload;
          const retryLegacy = await supabase
            .from('income')
            .insert([legacyPayload])
            .select(INCOME_SELECT)
            .single();
          newInc = retryLegacy.data;
          err = retryLegacy.error;
        }
      }

      if (err) throw err;
      setData((prev) => [newInc, ...prev]);
      return { data: newInc, error: null };
    } catch (err) {
      const msg = isIncomeMigrationError(err) ? INCOME_ALLOCATION_MIGRATION_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const updateIncome = async (id, updates) => {
    setLoading(true);
    setError(null);
    try {
      const existing = data.find((i) => i.id === id) || null;
      const payload = normalizeIncomePayload(updates, existing, true);

      let { data: updated, error: err } = await supabase
        .from('income')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select(INCOME_SELECT)
        .single();

      if (
        err &&
        isSchemaMissingError(err) &&
        'allocation_splits' in payload &&
        !payload.allocation_splits &&
        (!payload.budget_allocation || V2_1_INCOME_ALLOCATIONS.has(payload.budget_allocation))
      ) {
        const { allocation_splits: _omitSplits, ...v21Updates } = payload;
        const retry = await supabase
          .from('income')
          .update(v21Updates)
          .eq('id', id)
          .eq('user_id', user.id)
          .select(INCOME_SELECT)
          .single();
        updated = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      setData((prev) => prev.map((i) => (i.id === id ? updated : i)));
      return { data: updated, error: null };
    } catch (err) {
      const msg = isIncomeMigrationError(err) ? INCOME_ALLOCATION_MIGRATION_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteIncome = async (id) => {
    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('income')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setData((prev) => prev.filter((i) => i.id !== id));
      return { error: null };
    } catch (err) {
      setError(err.message);
      return { error: err.message };
    } finally {
      setLoading(false);
    }
  };

  return {
    data,
    income: data,
    loading,
    error,
    fetchIncome,
    addIncome,
    updateIncome,
    deleteIncome,
  };
};
