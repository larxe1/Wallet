import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { format } from 'date-fns';
import {
  isLinkedRecurringExpense,
  isSchemaMissingError,
  MIGRATION_REQUIRED_ERROR,
  resolveExpenseClass,
  V2_3_MIGRATION_REQUIRED_ERROR,
  V2_5_MIGRATION_REQUIRED_ERROR,
  V2_7_MIGRATION_REQUIRED_ERROR,
  V2_10_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';

const BATCH_INSERT_SIZE = 100;
import { fetchAllPages } from '../utils/supabasePagination';
import {
  claimKeywordUsageRecord,
  notifyKeywordUsageRecorded,
} from '../utils/smartCategories';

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
    sinking_fund_id: row.sinking_fund_id ?? null,
    installment_group_id: row.installment_group_id ?? null,
    installment_index: row.installment_index ?? null,
    installment_total: row.installment_total ?? null,
    client_request_id: row.client_request_id ?? null,
    recurring_occurrence_date: row.recurring_occurrence_date ?? null,
    receipt_path: row.receipt_path ?? null,
  };
}

function hasV210ExpenseFields(payload) {
  return Boolean(payload && 'receipt_path' in payload);
}

function stripV210ExpenseFields(payload) {
  const { receipt_path: _rp, ...rest } = payload;
  return rest;
}

function hasV28ExpenseFields(payload) {
  return Boolean(payload && 'recurring_occurrence_date' in payload);
}

function stripV28ExpenseFields(payload) {
  const { recurring_occurrence_date: _rod, ...rest } = payload;
  return rest;
}

function hasV27ExpenseFields(payload) {
  return Boolean(payload && 'sinking_fund_id' in payload);
}

function stripV27ExpenseFields(payload) {
  const { sinking_fund_id: _sf, ...rest } = payload;
  return rest;
}

function hasV25ExpenseFields(payload) {
  return (
    payload &&
    ('installment_group_id' in payload ||
      'installment_index' in payload ||
      'installment_total' in payload ||
      'client_request_id' in payload)
  );
}

function stripV25ExpenseFields(payload) {
  const {
    installment_group_id: _ig,
    installment_index: _ii,
    installment_total: _it,
    client_request_id: _cr,
    ...rest
  } = stripV27ExpenseFields(payload);
  return rest;
}

function stripEmergencyFundField(payload) {
  const { use_emergency_fund: _ef, ...rest } = stripV25ExpenseFields(payload);
  return rest;
}

function stripV2ExpenseFields(payload) {
  const {
    expense_class: _ec,
    variable_bill_id: _vb,
    use_emergency_fund: _ef,
    ...legacy
  } = stripV25ExpenseFields(payload);
  return legacy;
}

function buildExpenseInsertPayload(exp, userId, defaultWalletId = null) {
  const {
    _groupSplitDebts: _omitGroupSplit,
    wallets: _omitWallets,
    categories: _omitCategories,
    payment_methods: _omitPaymentMethods,
    ...cleanExp
  } = exp || {};
  const useEmergencyFund = Boolean(cleanExp.use_emergency_fund);
  const sinkingFundId = useEmergencyFund ? null : cleanExp.sinking_fund_id || null;
  const isSinking = Boolean(sinkingFundId);
  const expenseClass =
    !useEmergencyFund && !isSinking && isLinkedRecurringExpense(cleanExp)
      ? resolveExpenseClass(cleanExp.expense_class, exp?.categories?.name)
      : 'non_essential';
  const walletId = cleanExp.wallet_id || defaultWalletId || null;
  return {
    ...cleanExp,
    ...(walletId ? { wallet_id: walletId } : {}),
    expense_class: expenseClass,
    use_emergency_fund: useEmergencyFund,
    sinking_fund_id: sinkingFundId,
    ...(cleanExp.receipt_path !== undefined
      ? { receipt_path: cleanExp.receipt_path ? String(cleanExp.receipt_path).trim() : null }
      : {}),
    ...(useEmergencyFund || isSinking ? { variable_bill_id: null } : {}),
    user_id: userId,
    expense_date: cleanExp.expense_date || format(new Date(), 'yyyy-MM-dd'),
  };
}

async function runExpenseWriteWithFallback(payloadOrArray, execFn) {
  const items = Array.isArray(payloadOrArray) ? payloadOrArray : [payloadOrArray];
  const mapPayload = (fn) =>
    Array.isArray(payloadOrArray) ? payloadOrArray.map(fn) : fn(payloadOrArray);

  let current = payloadOrArray;
  let res = await execFn(current);

  if (res.error && isSchemaMissingError(res.error) && items.some(hasV210ExpenseFields)) {
    if (items.some((p) => p?.receipt_path)) {
      throw new Error(V2_10_MIGRATION_REQUIRED_ERROR);
    }
    current = mapPayload(stripV210ExpenseFields);
    res = await execFn(current);
  }

  if (res.error && isSchemaMissingError(res.error) && items.some(hasV28ExpenseFields)) {
    current = mapPayload(stripV28ExpenseFields);
    res = await execFn(current);
  }

  if (res.error && isSchemaMissingError(res.error) && items.some(hasV27ExpenseFields)) {
    if (items.some((p) => p.sinking_fund_id)) {
      throw new Error(V2_7_MIGRATION_REQUIRED_ERROR);
    }
    current = mapPayload(stripV27ExpenseFields);
    res = await execFn(current);
  }

  if (res.error && isSchemaMissingError(res.error) && items.some(hasV25ExpenseFields)) {
    current = mapPayload(stripV25ExpenseFields);
    res = await execFn(current);
  }

  if (res.error && isSchemaMissingError(res.error)) {
    if (items.some((p) => p.use_emergency_fund === true)) {
      throw new Error(V2_3_MIGRATION_REQUIRED_ERROR);
    }
    if (items.some((p) => 'use_emergency_fund' in p)) {
      current = mapPayload(stripEmergencyFundField);
      res = await execFn(current);
    }
    if (res.error && isSchemaMissingError(res.error)) {
      if (items.some((p) => p.variable_bill_id)) {
        throw new Error(MIGRATION_REQUIRED_ERROR);
      }
      current = mapPayload(stripV2ExpenseFields);
      res = await execFn(current);
    }
  }

  return res;
}

export const useExpenses = (month, year) => {
  const { user } = useAuth();
  const [data, setData] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const buildExpensesQuery = useCallback(
    (filters = {}) => () => {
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

      return query
        .order('expense_date', { ascending: false })
        .order('created_at', { ascending: false })
        .order('id', { ascending: true });
    },
    [user],
  );

  const fetchExpenses = useCallback(
    async (filters = {}, { silent = false } = {}) => {
      if (!user) return;
      if (!silent) setLoading(true);
      setError(null);
      try {
        const { data: expenses, error: err } = await fetchAllPages(buildExpensesQuery(filters));

        if (err) throw err;
        setData((expenses || []).map(normalizeExpenseRow));
      } catch (err) {
        setError(err.message);
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [user, buildExpensesQuery],
  );

  const fetchAllExpenses = useCallback(
    async (filters = {}) => {
      if (!user) return { data: [], error: null };
      try {
        const { data: expenses, error: err } = await fetchAllPages(buildExpensesQuery(filters));
        if (err) throw err;
        return { data: (expenses || []).map(normalizeExpenseRow), error: null };
      } catch (err) {
        return { data: null, error: err.message };
      }
    },
    [user, buildExpensesQuery],
  );

  useEffect(() => {
    if (month !== undefined && year !== undefined) {
      fetchExpenses({ month: month + 1, year }); // JS month is 0-indexed, Supabase uses 1-12 in this filter logic
    } else {
      fetchExpenses();
    }
  }, [user, month, year, fetchExpenses]);

  useEffect(() => {
    if (!user) return undefined;
    const handleRefresh = () => {
      if (month !== undefined && year !== undefined) {
        fetchExpenses({ month: month + 1, year }, { silent: true });
      } else {
        fetchExpenses({}, { silent: true });
      }
    };
    window.addEventListener('moneytracker:refresh-data', handleRefresh);
    return () => window.removeEventListener('moneytracker:refresh-data', handleRefresh);
  }, [user, month, year, fetchExpenses]);

  const recordCategoryKeywordUsage = (description, categoryId) => {
    if (!description || !categoryId || !user?.id) return;
    if (claimKeywordUsageRecord(user.id, description, categoryId)) {
      notifyKeywordUsageRecorded(user.id, description, categoryId);
      Promise.resolve(
        supabase.rpc('record_category_keyword_usage', {
          p_description: description,
          p_category_id: categoryId,
        }),
      )
        .then(() => {})
        .catch(() => {});
    }
  };

  const addExpense = async (expense) => {
    setLoading(true);
    setError(null);
    try {
      const payload = buildExpenseInsertPayload(expense, user.id);
      const { data: newExp, error: err } = await runExpenseWriteWithFallback(payload, (p) =>
        supabase.from('expenses').insert([p]).select(EXPENSE_SELECT).single(),
      );

      if (err) throw err;
      const normalized = normalizeExpenseRow(newExp);
      setData((prev) => [normalized, ...prev]);

      recordCategoryKeywordUsage(normalized?.description, normalized?.category_id);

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
      const payloads = expensesArray.map((exp) => buildExpenseInsertPayload(exp, user.id));
      const { data: newExps, error: err } = await runExpenseWriteWithFallback(payloads, (ps) =>
        supabase.from('expenses').insert(ps).select(EXPENSE_SELECT),
      );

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
      const nextSinkingFundId =
        updates.sinking_fund_id !== undefined ? updates.sinking_fund_id || null : undefined;

      let effectiveUseEf =
        nextUseEf !== undefined ? nextUseEf : Boolean(mergedCheck.use_emergency_fund);
      let effectiveSinkingId =
        nextSinkingFundId !== undefined
          ? nextSinkingFundId
          : mergedCheck.sinking_fund_id || null;

      const exclusivityUpdates = {};
      if (nextUseEf === true) {
        effectiveSinkingId = null;
        exclusivityUpdates.sinking_fund_id = null;
        exclusivityUpdates.variable_bill_id = null;
      } else if (nextSinkingFundId) {
        effectiveUseEf = false;
        exclusivityUpdates.use_emergency_fund = false;
        exclusivityUpdates.variable_bill_id = null;
      }

      const {
        _groupSplitDebts: _omitGroupSplit,
        wallets: _omitWallets,
        categories: _omitCategories,
        payment_methods: _omitPaymentMethods,
        ...sanitizedUpdates
      } = updates || {};

      const cleanUpdates = {
        ...sanitizedUpdates,
        ...(sanitizedUpdates.receipt_path !== undefined
          ? {
              receipt_path: sanitizedUpdates.receipt_path
                ? String(sanitizedUpdates.receipt_path).trim()
                : null,
            }
          : {}),
        ...(nextUseEf !== undefined ? { use_emergency_fund: nextUseEf } : {}),
        ...(nextSinkingFundId !== undefined ? { sinking_fund_id: nextSinkingFundId } : {}),
        ...exclusivityUpdates,
        ...(sanitizedUpdates.expense_class !== undefined
          ? {
              expense_class:
                !effectiveUseEf && !effectiveSinkingId && isLinkedRecurringExpense(mergedCheck)
                  ? resolveExpenseClass(sanitizedUpdates.expense_class, mergedCheck.categories?.name)
                  : 'non_essential',
            }
          : {}),
      };

      const { data: updated, error: err } = await runExpenseWriteWithFallback(cleanUpdates, (u) =>
        supabase
          .from('expenses')
          .update(u)
          .eq('id', id)
          .eq('user_id', user.id)
          .select(EXPENSE_SELECT)
          .single(),
      );

      if (err) throw err;
      const normalized = normalizeExpenseRow(updated);
      setData((prev) => prev.map((e) => (e.id === id ? normalized : e)));

      const categoryChanged =
        updates.category_id !== undefined &&
        (!existing || existing.category_id !== normalized?.category_id);
      const descriptionChanged =
        updates.description !== undefined &&
        (!existing ||
          String(existing.description || '').trim() !==
            String(normalized?.description || '').trim());
      if (categoryChanged || descriptionChanged) {
        recordCategoryKeywordUsage(normalized?.description, normalized?.category_id);
      }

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

  const updateInstallmentGroup = async (groupId, updates) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!groupId) return { data: null, error: 'Installment group ID is required.' };
    setLoading(true);
    setError(null);
    try {
      const {
        id: _omitId,
        user_id: _omitUser,
        installment_group_id: _omitGroup,
        installment_index: _omitIndex,
        installment_total: _omitTotal,
        ...cleanUpdates
      } = updates || {};

      const { data: updatedRows, error: err } = await supabase
        .from('expenses')
        .update(cleanUpdates)
        .eq('user_id', user.id)
        .eq('installment_group_id', groupId)
        .select(EXPENSE_SELECT);

      if (err) throw err;
      const normalized = (updatedRows || []).map(normalizeExpenseRow);
      const updatedMap = new Map(normalized.map((r) => [r.id, r]));
      setData((prev) => prev.map((e) => updatedMap.get(e.id) || e));
      return { data: normalized, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? V2_5_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteFutureInstallments = async (groupId, fromDateYmd) => {
    if (!user) return { deletedCount: 0, error: 'Not signed in' };
    if (!groupId || !fromDateYmd) {
      return { deletedCount: 0, error: 'Installment group ID and start date are required.' };
    }
    setLoading(true);
    setError(null);
    try {
      const { data: deletedRows, error: err } = await supabase
        .from('expenses')
        .delete()
        .eq('user_id', user.id)
        .eq('installment_group_id', groupId)
        .gte('expense_date', String(fromDateYmd).slice(0, 10))
        .select('id');

      if (err) throw err;
      const deletedIds = new Set((deletedRows || []).map((r) => r.id));
      setData((prev) => prev.filter((e) => !deletedIds.has(e.id)));
      return { deletedCount: deletedIds.size, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? V2_5_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { deletedCount: 0, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const bulkUpdateExpenses = async (ids, patch = {}) => {
    if (!user) return { data: null, updatedCount: 0, error: 'Not signed in' };
    const uniqueIds = [...new Set((Array.isArray(ids) ? ids : []).filter(Boolean))];
    if (uniqueIds.length === 0) {
      return { data: [], updatedCount: 0, error: null };
    }

    const cleanPatch = {};
    if (patch && typeof patch === 'object') {
      if ('category_id' in patch) cleanPatch.category_id = patch.category_id || null;
      if ('payment_method_id' in patch) cleanPatch.payment_method_id = patch.payment_method_id || null;
      if ('expense_class' in patch) {
        const cls = String(patch.expense_class || '').trim().toLowerCase();
        cleanPatch.expense_class = cls === 'essential' ? 'essential' : 'non_essential';
      }
    }

    if (Object.keys(cleanPatch).length === 0) {
      return { data: [], updatedCount: 0, error: 'No valid fields to update.' };
    }

    setLoading(true);
    setError(null);
    try {
      const { data: updatedRows, error: err } = await supabase
        .from('expenses')
        .update(cleanPatch)
        .eq('user_id', user.id)
        .in('id', uniqueIds)
        .select(EXPENSE_SELECT);

      if (err) throw err;
      const normalized = (updatedRows || []).map(normalizeExpenseRow);
      const updatedMap = new Map(normalized.map((r) => [r.id, r]));
      setData((prev) => prev.map((e) => updatedMap.get(e.id) || e));
      return { data: normalized, updatedCount: normalized.length, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, updatedCount: 0, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const bulkDeleteExpenses = async (ids) => {
    if (!user) return { deletedRows: [], error: 'Not signed in' };
    const uniqueIds = [...new Set((Array.isArray(ids) ? ids : []).filter(Boolean))];
    if (uniqueIds.length === 0) {
      return { deletedRows: [], error: null };
    }

    setLoading(true);
    setError(null);
    try {
      const { data: deletedRows, error: err } = await supabase
        .from('expenses')
        .delete()
        .eq('user_id', user.id)
        .in('id', uniqueIds)
        .select('*');

      if (err) throw err;
      const deletedIds = new Set((deletedRows || []).map((r) => r.id));
      setData((prev) => prev.filter((e) => !deletedIds.has(e.id)));
      return { deletedRows: deletedRows || [], error: null };
    } catch (err) {
      const msg = err.message || 'Failed to delete selected expenses.';
      setError(msg);
      return { deletedRows: [], error: msg };
    } finally {
      setLoading(false);
    }
  };

  const resolveDefaultWalletId = async (providedWalletId = null) => {
    if (providedWalletId) return providedWalletId;
    const loadedWalletId = data.find((e) => e?.wallet_id)?.wallet_id || null;
    if (loadedWalletId) return loadedWalletId;
    try {
      const { data: walletRows, error: wErr } = await supabase
        .from('wallets')
        .select('id')
        .eq('user_id', user.id)
        .order('sort_order', { ascending: true })
        .order('id', { ascending: true })
        .limit(1);
      if (wErr) return null;
      return walletRows?.[0]?.id || null;
    } catch {
      return null;
    }
  };

  const insertExpensesBatch = async (
    rows,
    { defaultWalletId = null, onConflict = undefined } = {},
  ) => {
    if (!user) return { data: null, insertedCount: 0, error: 'Not signed in' };
    const inputRows = Array.isArray(rows) ? rows.filter(Boolean) : [];
    if (inputRows.length === 0) {
      return { data: [], insertedCount: 0, error: null };
    }

    setLoading(true);
    setError(null);
    const allInserted = [];
    try {
      const needsWallet = inputRows.some((r) => !r?.wallet_id);
      const fallbackWalletId = needsWallet
        ? await resolveDefaultWalletId(defaultWalletId)
        : defaultWalletId;

      const payloads = inputRows.map((row) =>
        buildExpenseInsertPayload(row, user.id, fallbackWalletId),
      );

      for (let i = 0; i < payloads.length; i += BATCH_INSERT_SIZE) {
        const chunk = payloads.slice(i, i + BATCH_INSERT_SIZE);
        const { data: insertedChunk, error: err } = await runExpenseWriteWithFallback(
          chunk,
          (ps) => {
            const table = supabase.from('expenses');
            const query = onConflict
              ? table.upsert(ps, { onConflict })
              : table.insert(ps);
            return query.select(EXPENSE_SELECT);
          },
        );

        if (err) throw err;
        allInserted.push(...(insertedChunk || []).map(normalizeExpenseRow));
      }

      if (allInserted.length > 0) {
        const insertedIds = new Set(allInserted.map((r) => r.id));
        setData((prev) => [...allInserted, ...prev.filter((e) => !insertedIds.has(e.id))]);
      }

      return { data: allInserted, insertedCount: allInserted.length, error: null };
    } catch (err) {
      if (allInserted.length > 0) {
        const insertedIds = new Set(allInserted.map((r) => r.id));
        setData((prev) => [...allInserted, ...prev.filter((e) => !insertedIds.has(e.id))]);
      }
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: allInserted, insertedCount: allInserted.length, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const restoreExpensesRows = async (rows) => {
    return insertExpensesBatch(rows, { onConflict: 'id' });
  };

  return {
    data,
    expenses: data,
    loading,
    error,
    fetchExpenses,
    fetchAllExpenses,
    addExpense,
    addMultipleExpenses,
    updateExpense,
    deleteExpense,
    bulkUpdateExpenses,
    bulkDeleteExpenses,
    insertExpensesBatch,
    restoreExpensesRows,
    updateInstallmentGroup,
    deleteFutureInstallments,
  };
};
