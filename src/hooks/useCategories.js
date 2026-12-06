import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import { isSchemaMissingError, V2_5_MIGRATION_REQUIRED_ERROR } from '../utils/budgetMath';

function isMissingRpcError(err) {
  if (!err) return false;
  if (isSchemaMissingError(err)) return true;
  const code = String(err.code || '').toUpperCase();
  const msg = String(err.message || err.details || '').toLowerCase();
  return code === 'PGRST202' || code === '42883' || msg.includes('could not find the function');
}

export const useCategories = () => {
  const { user } = useAuth();
  const [data, setData] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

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
  }, [user]);

  const addCategory = async (category) => {
    setLoading(true);
    try {
      const { data: newCategory, error: err } = await supabase
        .from('categories')
        .insert([{ ...category, user_id: user.id }])
        .select()
        .single();
        
      if (err) throw err;
      setData(prev => [...prev, newCategory]);
      return { data: newCategory, error: null };
    } catch (err) {
      setError(err.message);
      return { data: null, error: err.message };
    } finally {
      setLoading(false);
    }
  };

  const updateCategory = async (id, updates) => {
    setLoading(true);
    try {
      const { data: updatedCategory, error: err } = await supabase
        .from('categories')
        .update(updates)
        .eq('id', id)
        .eq('user_id', user.id)
        .select()
        .single();
        
      if (err) throw err;
      setData(prev => prev.map(c => c.id === id ? updatedCategory : c));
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
    loading,
    error,
    fetchCategories,
    addCategory,
    updateCategory,
    deleteCategory,
    getCategoryUsageCount,
    mergeCategory,
  };
};
