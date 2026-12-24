import { useState, useEffect, useCallback, useRef } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  fromCents,
  isSchemaMissingError,
  toCents,
  V2_5_MIGRATION_REQUIRED_ERROR,
  V2_10_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';
import {
  claimKeywordUsageRecord,
  extractTokens,
  normalizePhrase,
  notifyKeywordUsageRecorded,
  subscribeKeywordUsageRecorded,
} from '../utils/smartCategories';

function normalizeMonthlyCap(raw) {
  if (raw === undefined) return { provided: false, value: undefined, error: null };
  if (raw === null || raw === '') return { provided: true, value: null, error: null };
  const parsed = Number(raw);
  if (!Number.isFinite(parsed) || parsed <= 0) {
    return {
      provided: true,
      value: null,
      error: 'Monthly cap must be greater than zero.',
    };
  }
  return { provided: true, value: fromCents(toCents(parsed)), error: null };
}

function stripMonthlyCap(payload) {
  if (!payload || typeof payload !== 'object') return payload;
  const { monthly_cap: _omitCap, ...rest } = payload;
  return rest;
}

function isMissingRpcError(err) {
  if (!err) return false;
  if (isSchemaMissingError(err)) return true;
  const code = String(err.code || '').toUpperCase();
  const msg = String(err.message || err.details || '').toLowerCase();
  return code === 'PGRST202' || code === '42883' || msg.includes('could not find the function');
}

export const useCategories = () => {
  const { user } = useAuth();
  const instanceIdRef = useRef(Symbol('useCategories'));
  const [data, setData] = useState([]);
  const [keywordStats, setKeywordStats] = useState([]);
  const [usageMap, setUsageMap] = useState({});
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const applyOptimisticKeywordUsage = useCallback((description, categoryId) => {
    const phrase = normalizePhrase(description);
    if (!categoryId || phrase.length < 2) return;
    const tokens = extractTokens(phrase);
    const nowIso = new Date().toISOString();

    setKeywordStats((prev) => {
      const next = [...(prev || [])];
      const bump = (keywordType, keyword) => {
        const idx = next.findIndex(
          (row) =>
            row.keyword_type === keywordType &&
            row.keyword === keyword &&
            row.category_id === categoryId,
        );
        if (idx >= 0) {
          next[idx] = {
            ...next[idx],
            hit_count: (Number(next[idx].hit_count) || 0) + 1,
            last_used_at: nowIso,
          };
        } else {
          next.push({
            keyword_type: keywordType,
            keyword,
            category_id: categoryId,
            hit_count: 1,
            last_used_at: nowIso,
          });
        }
      };

      bump('phrase', phrase);
      for (const tok of tokens) {
        bump('token', tok);
      }
      return next;
    });

    setUsageMap((prev) => {
      const existing = prev?.[categoryId] || { recent_count: 0, total_count: 0 };
      return {
        ...(prev || {}),
        [categoryId]: {
          recent_count: (Number(existing.recent_count) || 0) + 1,
          total_count: (Number(existing.total_count) || 0) + 1,
        },
      };
    });
  }, []);

  const refreshSmartStats = useCallback(async () => {
    if (!user) return;
    try {
      const [statsRes, usageRes] = await Promise.all([
        supabase
          .from('category_keyword_stats')
          .select('keyword, keyword_type, category_id, hit_count, last_used_at')
          .eq('user_id', user.id),
        supabase.rpc('get_category_usage_summary'),
      ]);

      if (!statsRes.error) {
        setKeywordStats(statsRes.data || []);
      } else if (isSchemaMissingError(statsRes.error)) {
        setKeywordStats([]);
      }

      if (!usageRes.error) {
        const nextMap = {};
        for (const row of usageRes.data || []) {
          if (!row?.category_id) continue;
          nextMap[row.category_id] = {
            recent_count: Number(row.recent_count || 0),
            total_count: Number(row.total_count || 0),
          };
        }
        setUsageMap(nextMap);
      } else if (isMissingRpcError(usageRes.error)) {
        setUsageMap({});
      }
    } catch {
      // Pre-migration graceful fallback: leave smart stats empty without crashing
    }
  }, [user]);

  const recordKeywordUsage = useCallback(
    async (description, categoryId) => {
      if (!user || !categoryId) return { error: null };
      const phrase = normalizePhrase(description);
      if (phrase.length < 2) return { error: null };

      if (!claimKeywordUsageRecord(user.id, description, categoryId)) {
        return { error: null };
      }

      applyOptimisticKeywordUsage(description, categoryId);
      notifyKeywordUsageRecorded(user.id, description, categoryId, instanceIdRef.current);

      try {
        const { error: err } = await supabase.rpc('record_category_keyword_usage', {
          p_description: description,
          p_category_id: categoryId,
        });
        if (err && !isMissingRpcError(err)) {
          return { error: err.message };
        }
        return { error: null };
      } catch (err) {
        if (isMissingRpcError(err)) return { error: null };
        return { error: err.message };
      }
    },
    [user, applyOptimisticKeywordUsage],
  );

  const fetchCategories = async () => {
    if (!user) return;
    setLoading(true);
    setError(null);
    try {
      const { data: categories, error: err } = await supabase
        .from('categories')
        .select('*')
        .eq('user_id', user.id)
        .order('sort_order', { ascending: true })
        .order('id', { ascending: true });
        
      if (err) throw err;
      setData(categories || []);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchCategories();
    refreshSmartStats();
  }, [user, refreshSmartStats]);

  useEffect(() => {
    if (!user) return undefined;
    return subscribeKeywordUsageRecorded(({ userId, description, categoryId, sourceId }) => {
      if (userId !== user.id || sourceId === instanceIdRef.current) return;
      applyOptimisticKeywordUsage(description, categoryId);
    });
  }, [user, applyOptimisticKeywordUsage]);

  const addCategory = async (category) => {
    if (!user) return { data: null, error: 'Not signed in' };
    const input =
      typeof category === 'string'
        ? { name: category }
        : category && typeof category === 'object'
          ? { ...category }
          : {};
    const capCheck = normalizeMonthlyCap(input.monthly_cap);
    if (capCheck.error) {
      setError(capCheck.error);
      return { data: null, error: capCheck.error };
    }

    const payload = { ...input, user_id: user.id };
    if (capCheck.provided) {
      payload.monthly_cap = capCheck.value;
    }

    setLoading(true);
    setError(null);
    try {
      let { data: newCategory, error: err } = await supabase
        .from('categories')
        .insert([payload])
        .select()
        .single();

      if (err && isSchemaMissingError(err) && 'monthly_cap' in payload) {
        if (payload.monthly_cap !== null && payload.monthly_cap !== undefined) {
          throw new Error(V2_10_MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('categories')
          .insert([stripMonthlyCap(payload)])
          .select()
          .single();
        newCategory = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      setData((prev) => [...prev, newCategory]);
      return { data: newCategory, error: null };
    } catch (err) {
      setError(err.message);
      return { data: null, error: err.message };
    } finally {
      setLoading(false);
    }
  };

  const updateCategory = async (id, updates) => {
    if (!user) return { data: null, error: 'Not signed in' };
    const input = updates && typeof updates === 'object' ? { ...updates } : {};
    const capCheck = normalizeMonthlyCap(input.monthly_cap);
    if (capCheck.error) {
      setError(capCheck.error);
      return { data: null, error: capCheck.error };
    }

    const payload = { ...input };
    if (capCheck.provided) {
      payload.monthly_cap = capCheck.value;
    }

    setLoading(true);
    setError(null);
    try {
      let { data: updatedCategory, error: err } = await supabase
        .from('categories')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select()
        .single();

      if (err && isSchemaMissingError(err) && 'monthly_cap' in payload) {
        if (payload.monthly_cap !== null && payload.monthly_cap !== undefined) {
          throw new Error(V2_10_MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('categories')
          .update(stripMonthlyCap(payload))
          .eq('id', id)
          .eq('user_id', user.id)
          .select()
          .single();
        updatedCategory = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      setData((prev) => prev.map((c) => (c.id === id ? updatedCategory : c)));
      return { data: updatedCategory, error: null };
    } catch (err) {
      setError(err.message);
      return { data: null, error: err.message };
    } finally {
      setLoading(false);
    }
  };

  const deleteCategory = async (id) => {
    setLoading(true);
    try {
      const { error: err } = await supabase
        .from('categories')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);
        
      if (err) throw err;
      setData(prev => prev.filter(c => c.id !== id));
      return { error: null };
    } catch (err) {
      setError(err.message);
      return { error: err.message };
    } finally {
      setLoading(false);
    }
  };

  const getCategoryUsageCount = useCallback(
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
            .eq('category_id', id),
          supabase
            .from('recurring_transactions')
            .select('id', { count: 'exact', head: true })
            .eq('user_id', user.id)
            .eq('category_id', id),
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

  const mergeCategory = async (sourceId, targetId) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!sourceId || !targetId) {
      return { data: null, error: 'Source and target category IDs are required.' };
    }
    if (sourceId === targetId) {
      return { data: null, error: 'Cannot merge a category into itself.' };
    }
    setLoading(true);
    setError(null);
    try {
      const { data: result, error: err } = await supabase.rpc('merge_categories', {
        p_source_id: sourceId,
        p_target_id: targetId,
      });

      if (err) throw err;
      setData((prev) => prev.filter((c) => c.id !== sourceId));
      return {
        data: {
          moved_expenses: Number(result?.moved_expenses || 0),
          moved_recurring: Number(result?.moved_recurring || 0),
        },
        error: null,
      };
    } catch (err) {
      const msg = isMissingRpcError(err) ? V2_5_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  return {
    data,
    categories: data,
    keywordStats,
    usageMap,
    loading,
    error,
    fetchCategories,
    refreshSmartStats,
    recordKeywordUsage,
    addCategory,
    updateCategory,
    deleteCategory,
    getCategoryUsageCount,
    mergeCategory,
  };
};
