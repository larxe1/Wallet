import { useState, useEffect } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { format } from 'date-fns';
import {
  isLinkedRecurringExpense,
  isSchemaMissingError,
  MIGRATION_REQUIRED_ERROR,
  resolveExpenseClass,
  V2_3_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';

const EXPENSE_SELECT = `
  *,
  wallets(name, color),
  categories(name, icon),
  payment_methods(label, type)
`;

function normalizeExpenseRow(row) {
  if (!row) return row;
  const resolvedClass = isLinkedRecurringExpense(row)
    ? resolveExpenseClass(row.expense_class, row.categories?.name)
    : 'non_essential';
  return {
    ...row,
    expense_class: resolvedClass,
    variable_bill_id: row.variable_bill_id ?? null,
    use_emergency_fund: Boolean(row.use_emergency_fund),
  };
}

function stripEmergencyFundField(payload) {
  const { use_emergency_fund: _ef, ...rest } = payload;
  return rest;
}

function stripV2ExpenseFields(payload) {
  const { expense_class: _ec, variable_bill_id: _vb, use_emergency_fund: _ef, ...legacy } = payload;
  return legacy;
}

export const useExpenses = (month, year) => {
  const { user } = useAuth();
  const [data, setData] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const fetchExpenses = async (filters = {}) => {
    if (!user) return;
    setLoading(true);
    setError(null);
    try {
      let query = supabase
        .from('expenses')
        .select(EXPENSE_SELECT)
        .eq('user_id', user.id);

      if (filters.walletId) {
        query = query.eq('wallet_id', filters.walletId);
      }
      if (filters.categoryId) {
        query = query.eq('category_id', filters.categoryId);
      }
      if (filters.paymentMethodId) {
        query = query.eq('payment_method_id', filters.paymentMethodId);
      }
      if (filters.startDate) {
        query = query.gte('expense_date', filters.startDate);
      }
      if (filters.endDate) {
        query = query.lte('expense_date', filters.endDate);
      }
      if (filters.year && filters.month) {
        const start = new Date(filters.year, filters.month - 1, 1);
        const end = new Date(filters.year, filters.month, 0);
        query = query
          .gte('expense_date', format(start, 'yyyy-MM-dd'))
          .lte('expense_date', format(end, 'yyyy-MM-dd'));
      }

      query = query.order('expense_date', { ascending: false });

      const { data: expenses, error: err } = await query;

      if (err) throw err;
      setData((expenses || []).map(normalizeExpenseRow));
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (month !== undefined && year !== undefined) {
      fetchExpenses({ month: month + 1, year }); // JS month is 0-indexed, Supabase uses 1-12 in this filter logic
    } else {
      fetchExpenses();
    }
  }, [user, month, year]);

  const addExpense = async (expense) => {
    setLoading(true);
    setError(null);
    try {
      const useEmergencyFund = Boolean(expense.use_emergency_fund);
      const expenseClass =
        !useEmergencyFund && isLinkedRecurringExpense(expense)
          ? resolveExpenseClass(expense.expense_class, expense.categories?.name)
          : 'non_essential';
      const payload = {
        ...expense,
        expense_class: expenseClass,
        use_emergency_fund: useEmergencyFund,
        ...(useEmergencyFund ? { variable_bill_id: null } : {}),
        user_id: user.id,
        expense_date: expense.expense_date || format(new Date(), 'yyyy-MM-dd'),
      };
      let { data: newExp, error: err } = await supabase
        .from('expenses')
        .insert([payload])
        .select(EXPENSE_SELECT)
        .single();

      if (err && isSchemaMissingError(err)) {
        if (payload.use_emergency_fund) {
          throw new Error(V2_3_MIGRATION_REQUIRED_ERROR);
        }
        const retryWithoutEf = await supabase
          .from('expenses')
          .insert([stripEmergencyFundField(payload)])
          .select(EXPENSE_SELECT)
          .single();
        newExp = retryWithoutEf.data;
        err = retryWithoutEf.error;

        if (err && isSchemaMissingError(err)) {
          if (payload.variable_bill_id) {
            throw new Error(MIGRATION_REQUIRED_ERROR);
          }
          const retry = await supabase
            .from('expenses')
            .insert([stripV2ExpenseFields(payload)])
            .select(EXPENSE_SELECT)
            .single();
          newExp = retry.data;
          err = retry.error;
        }
      }

      if (err) throw err;
      const normalized = normalizeExpenseRow(newExp);
      setData((prev) => [normalized, ...prev]);
      return { data: normalized, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const addMultipleExpenses = async (expensesArray) => {
    setLoading(true);
    setError(null);
    try {
      const payloads = expensesArray.map((exp) => {
        const useEmergencyFund = Boolean(exp.use_emergency_fund);
        return {
          ...exp,
          expense_class:
            !useEmergencyFund && isLinkedRecurringExpense(exp)
              ? resolveExpenseClass(exp.expense_class, exp.categories?.name)
              : 'non_essential',
          use_emergency_fund: useEmergencyFund,
          ...(useEmergencyFund ? { variable_bill_id: null } : {}),
          user_id: user.id,
          expense_date: exp.expense_date || format(new Date(), 'yyyy-MM-dd'),
        };
      });

      let { data: newExps, error: err } = await supabase
        .from('expenses')
        .insert(payloads)
        .select(EXPENSE_SELECT);

      if (err && isSchemaMissingError(err)) {
        if (payloads.some((p) => p.use_emergency_fund)) {
          throw new Error(V2_3_MIGRATION_REQUIRED_ERROR);
        }
        const retryWithoutEf = await supabase
          .from('expenses')
          .insert(payloads.map(stripEmergencyFundField))
          .select(EXPENSE_SELECT);
        newExps = retryWithoutEf.data;
        err = retryWithoutEf.error;

        if (err && isSchemaMissingError(err)) {
          if (payloads.some((p) => p.variable_bill_id)) {
            throw new Error(MIGRATION_REQUIRED_ERROR);
          }
          const retry = await supabase
            .from('expenses')
            .insert(payloads.map(stripV2ExpenseFields))
            .select(EXPENSE_SELECT);
          newExps = retry.data;
          err = retry.error;
        }
      }

      if (err) throw err;
      const normalized = (newExps || []).map(normalizeExpenseRow);
      setData((prev) => [...normalized, ...prev]);
      return { data: normalized, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const updateExpense = async (id, updates) => {
    setLoading(true);
    setError(null);
    try {
      const existing = data.find((e) => e.id === id);
      const mergedCheck = existing ? { ...existing, ...updates } : updates;
      const nextUseEf =
        updates.use_emergency_fund !== undefined
          ? Boolean(updates.use_emergency_fund)
          : undefined;
      const effectiveUseEf =
        nextUseEf !== undefined ? nextUseEf : Boolean(mergedCheck.use_emergency_fund);
      const cleanUpdates = {
        ...updates,
        ...(nextUseEf !== undefined ? { use_emergency_fund: nextUseEf } : {}),
        ...(nextUseEf === true ? { variable_bill_id: null } : {}),
        ...(updates.expense_class !== undefined
          ? {
              expense_class:
                !effectiveUseEf && isLinkedRecurringExpense(mergedCheck)
                  ? resolveExpenseClass(updates.expense_class, mergedCheck.categories?.name)
                  : 'non_essential',
            }
          : {}),
      };

      let { data: updated, error: err } = await supabase
        .from('expenses')
        .update(cleanUpdates)
        .eq('id', id)
        .eq('user_id', user.id)
        .select(EXPENSE_SELECT)
        .single();

      if (err && isSchemaMissingError(err)) {
        if (cleanUpdates.use_emergency_fund === true) {
          throw new Error(V2_3_MIGRATION_REQUIRED_ERROR);
        }
        if ('use_emergency_fund' in cleanUpdates) {
          const retryWithoutEf = await supabase
            .from('expenses')
            .update(stripEmergencyFundField(cleanUpdates))
            .eq('id', id)
            .eq('user_id', user.id)
            .select(EXPENSE_SELECT)
            .single();
          updated = retryWithoutEf.data;
          err = retryWithoutEf.error;
        }
        if (err && isSchemaMissingError(err)) {
          if (cleanUpdates.variable_bill_id) {
            throw new Error(MIGRATION_REQUIRED_ERROR);
          }
          const retry = await supabase
            .from('expenses')
            .update(stripV2ExpenseFields(cleanUpdates))
            .eq('id', id)
            .eq('user_id', user.id)
            .select(EXPENSE_SELECT)
            .single();
          updated = retry.data;
          err = retry.error;
        }
      }

      if (err) throw err;
      const normalized = normalizeExpenseRow(updated);
      setData((prev) => prev.map((e) => (e.id === id ? normalized : e)));
      return { data: normalized, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteExpense = async (id) => {
    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('expenses')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setData((prev) => prev.filter((e) => e.id !== id));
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
    expenses: data,
    loading,
    error,
    fetchExpenses,
    addExpense,
    addMultipleExpenses,
    updateExpense,
    deleteExpense,
  };
};
