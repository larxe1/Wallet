import { useState, useEffect } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { format } from 'date-fns';
import { isSchemaMissingError } from '../utils/budgetMath';

const INCOME_ALLOCATION_MIGRATION_ERROR =
  'Run supabase/migrations/20261201_v2_1_income_allocation.sql in Supabase SQL Editor first.';

const INCOME_SELECT = `
  *,
  wallets(name, color)
`;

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
      const payload = {
        ...income,
        user_id: user.id,
        income_date: income.income_date || format(new Date(), 'yyyy-MM-dd'),
      };
      let { data: newInc, error: err } = await supabase
        .from('income')
        .insert([payload])
        .select(INCOME_SELECT)
        .single();

      if (
        err &&
        isSchemaMissingError(err) &&
        (!payload.budget_allocation || payload.budget_allocation === 'exclude') &&
        !payload.sinking_fund_id
      ) {
        const {
          budget_allocation: _omitAlloc,
          sinking_fund_id: _omitFund,
          ...legacyPayload
        } = payload;
        const retry = await supabase
          .from('income')
          .insert([legacyPayload])
          .select(INCOME_SELECT)
          .single();
        newInc = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      setData((prev) => [newInc, ...prev]);
      return { data: newInc, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? INCOME_ALLOCATION_MIGRATION_ERROR : err.message;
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
      const { data: updated, error: err } = await supabase
        .from('income')
        .update(updates)
        .eq('id', id)
        .eq('user_id', user.id)
        .select(INCOME_SELECT)
        .single();

      if (err) throw err;
      setData((prev) => prev.map((i) => (i.id === id ? updated : i)));
      return { data: updated, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? INCOME_ALLOCATION_MIGRATION_ERROR : err.message;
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
