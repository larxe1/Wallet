import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  fromCents,
  isSchemaMissingError,
  toCents,
  V2_10_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';

function sortTemplates(list) {
  return [...(list || [])].sort((a, b) => {
    const ao = Number.isFinite(Number(a?.sort_order)) ? Number(a.sort_order) : 0;
    const bo = Number.isFinite(Number(b?.sort_order)) ? Number(b.sort_order) : 0;
    if (ao !== bo) return ao - bo;
    return String(a?.created_at || '').localeCompare(String(b?.created_at || ''));
  });
}

function normalizeExpenseClass(value) {
  return String(value || '').trim().toLowerCase() === 'essential'
    ? 'essential'
    : 'non_essential';
}

export const useExpenseTemplates = () => {
  const { user } = useAuth();
  const [templates, setTemplates] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [migrationMissing, setMigrationMissing] = useState(false);

  const fetchTemplates = useCallback(async ({ silent = false } = {}) => {
    if (!user) return { data: [], error: null };
    if (!silent) setLoading(true);
    setError(null);
    try {
      const { data, error: err } = await supabase
        .from('expense_templates')
        .select('*')
        .eq('user_id', user.id)
        .order('sort_order', { ascending: true })
        .order('created_at', { ascending: true });

      if (err) throw err;
      const sorted = sortTemplates(data || []);
      setMigrationMissing(false);
      setTemplates(sorted);
      return { data: sorted, error: null };
    } catch (err) {
      if (isSchemaMissingError(err)) {
        setMigrationMissing(true);
        setTemplates([]);
        return { data: [], error: null };
      }
      const msg = err?.message || 'Failed to load expense templates.';
      setError(msg);
      return { data: null, error: msg };
    } finally {
      if (!silent) setLoading(false);
    }
  }, [user]);

  useEffect(() => {
    fetchTemplates();
  }, [fetchTemplates]);

  useEffect(() => {
    if (!user) return undefined;
    const handleRefresh = () => {
      fetchTemplates({ silent: true });
    };
    window.addEventListener('moneytracker:refresh-data', handleRefresh);
    return () => window.removeEventListener('moneytracker:refresh-data', handleRefresh);
  }, [user, fetchTemplates]);

  const createTemplate = async (input) => {
    if (!user) return { data: null, error: 'Not signed in' };
    const name = String(input?.name || '').trim();
    const parsedAmount = Number(input?.amount);
    if (!name) {
      const msg = 'Template name is required.';
      setError(msg);
      return { data: null, error: msg };
    }
    if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
      const msg = 'Template amount must be greater than zero.';
      setError(msg);
      return { data: null, error: msg };
    }

    setLoading(true);
    setError(null);
    try {
      const payload = {
        user_id: user.id,
        name,
        amount: fromCents(toCents(parsedAmount)),
        description: input?.description ? String(input.description).trim() : null,
        category_id: input?.category_id || null,
        payment_method_id: input?.payment_method_id || null,
        expense_class: normalizeExpenseClass(input?.expense_class),
        sort_order: Number.isFinite(Number(input?.sort_order))
          ? Math.trunc(Number(input.sort_order))
          : templates.length,
      };

      const { data: created, error: err } = await supabase
        .from('expense_templates')
        .insert([payload])
        .select('*')
        .single();

      if (err) throw err;
      setMigrationMissing(false);
      setTemplates((prev) => sortTemplates([...prev, created]));
      return { data: created, error: null };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setMigrationMissing(true);
      const msg = isMissing ? V2_10_MIGRATION_REQUIRED_ERROR : err?.message || 'Failed to create template.';
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const updateTemplate = async (id, updates) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!id) return { data: null, error: 'Template ID is required.' };

    const payload = {};
    if (updates?.name !== undefined) {
      const name = String(updates.name || '').trim();
      if (!name) {
        const msg = 'Template name is required.';
        setError(msg);
        return { data: null, error: msg };
      }
      payload.name = name;
    }
    if (updates?.amount !== undefined) {
      const parsedAmount = Number(updates.amount);
      if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
        const msg = 'Template amount must be greater than zero.';
        setError(msg);
        return { data: null, error: msg };
      }
      payload.amount = fromCents(toCents(parsedAmount));
    }
    if (updates?.description !== undefined) {
      payload.description = updates.description ? String(updates.description).trim() : null;
    }
    if (updates?.category_id !== undefined) {
      payload.category_id = updates.category_id || null;
    }
    if (updates?.payment_method_id !== undefined) {
      payload.payment_method_id = updates.payment_method_id || null;
    }
    if (updates?.expense_class !== undefined) {
      payload.expense_class = normalizeExpenseClass(updates.expense_class);
    }
    if (updates?.sort_order !== undefined && Number.isFinite(Number(updates.sort_order))) {
      payload.sort_order = Math.trunc(Number(updates.sort_order));
    }

    if (Object.keys(payload).length === 0) {
      const existing = templates.find((t) => t.id === id) || null;
      return { data: existing, error: null };
    }

    setLoading(true);
    setError(null);
    try {
      const { data: updated, error: err } = await supabase
        .from('expense_templates')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select('*')
        .single();

      if (err) throw err;
      setMigrationMissing(false);
      setTemplates((prev) => sortTemplates(prev.map((t) => (t.id === id ? updated : t))));
      return { data: updated, error: null };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setMigrationMissing(true);
      const msg = isMissing ? V2_10_MIGRATION_REQUIRED_ERROR : err?.message || 'Failed to update template.';
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteTemplate = async (id) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!id) return { data: null, error: 'Template ID is required.' };

    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('expense_templates')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setTemplates((prev) => prev.filter((t) => t.id !== id));
      return { data: { id }, error: null };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setMigrationMissing(true);
      const msg = isMissing ? V2_10_MIGRATION_REQUIRED_ERROR : err?.message || 'Failed to delete template.';
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  return {
    templates,
    loading,
    error,
    fetchTemplates,
    createTemplate,
    updateTemplate,
    deleteTemplate,
    migrationMissing,
  };
};
