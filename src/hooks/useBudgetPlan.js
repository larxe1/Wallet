import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  computeBudgetPlan,
  DEFAULT_BUDGET_SETTINGS,
  isSchemaMissingError,
  MIGRATION_REQUIRED_ERROR,
  todayLocalYmd,
  V2_4_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';
import { fetchAllPages } from '../utils/supabasePagination';

function normalizeBudgetSettings(raw, userId) {
  const merged = { ...DEFAULT_BUDGET_SETTINGS, ...(raw || {}) };
  if (userId && !merged.user_id) {
    merged.user_id = userId;
  }
  const rawGrocery =
    raw?.grocery_budget !== undefined && raw?.grocery_budget !== null && raw?.grocery_budget !== ''
      ? Number(raw.grocery_budget)
      : DEFAULT_BUDGET_SETTINGS.grocery_budget;
  merged.grocery_budget = Number.isFinite(rawGrocery)
    ? Math.max(0, rawGrocery)
    : DEFAULT_BUDGET_SETTINGS.grocery_budget;
  const rawUtilities =
    raw?.utilities_budget !== undefined &&
    raw?.utilities_budget !== null &&
    raw?.utilities_budget !== ''
      ? Number(raw.utilities_budget)
      : DEFAULT_BUDGET_SETTINGS.utilities_budget;
  merged.utilities_budget = Number.isFinite(rawUtilities)
    ? Math.max(0, rawUtilities)
    : DEFAULT_BUDGET_SETTINGS.utilities_budget;
  return merged;
}

function sortBucketTransfersDesc(list) {
  return [...(list || [])].sort((a, b) => {
    const da = String(a?.transfer_date || '');
    const db = String(b?.transfer_date || '');
    if (db !== da) return db.localeCompare(da);
    return String(b?.created_at || '').localeCompare(String(a?.created_at || ''));
  });
}

/**
 * Manages budget_settings, sinking_funds, variable_bill_months, and bucket_transfers with pre-migration resilience.
 * Note: `month` follows the JS 0-indexed convention (0..11), matching useExpenses / useIncome / useDashboard.
 */
export const useBudgetPlan = (month, year) => {
  const { user } = useAuth();
  const now = new Date();
  const targetYear = year !== undefined ? Number(year) : now.getFullYear();
  const targetMonth1Based =
    month !== undefined ? Math.min(12, Math.max(1, Number(month) + 1)) : now.getMonth() + 1;

  const [budgetSettings, setBudgetSettings] = useState(DEFAULT_BUDGET_SETTINGS);
  const [sinkingFunds, setSinkingFunds] = useState([]);
  const [variableBillMonths, setVariableBillMonths] = useState([]);
  const [bucketTransfers, setBucketTransfers] = useState([]);
  const [schemaMigrationRequired, setSchemaMigrationRequired] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const refreshBudgetPlan = useCallback(async () => {
    if (!user) return;
    setLoading(true);
    setError(null);
    let missingSchema = false;

    try {
      const [settingsRes, fundsRes, vbmRes, transfersRes] = await Promise.all([
        supabase
          .from('budget_settings')
          .select('*')
          .eq('user_id', user.id)
          .maybeSingle(),
        fetchAllPages(() =>
          supabase
            .from('sinking_funds')
            .select('*')
            .eq('user_id', user.id)
            .order('target_date', { ascending: true })
            .order('id', { ascending: true }),
        ),
        fetchAllPages(() =>
          supabase
            .from('variable_bill_months')
            .select('*')
            .eq('user_id', user.id)
            .order('id', { ascending: true }),
        ),
        fetchAllPages(() =>
          supabase
            .from('bucket_transfers')
            .select('*')
            .eq('user_id', user.id)
            .order('transfer_date', { ascending: false })
            .order('created_at', { ascending: false })
            .order('id', { ascending: true }),
        ),
      ]);

      if (settingsRes.error) {
        if (isSchemaMissingError(settingsRes.error)) {
          missingSchema = true;
          setBudgetSettings(normalizeBudgetSettings(null, user.id));
        } else {
          throw settingsRes.error;
        }
      } else {
        setBudgetSettings(normalizeBudgetSettings(settingsRes.data, user.id));
      }

      if (fundsRes.error) {
        if (isSchemaMissingError(fundsRes.error)) {
          missingSchema = true;
          setSinkingFunds([]);
        } else {
          throw fundsRes.error;
        }
      } else {
        setSinkingFunds(fundsRes.data || []);
      }

      if (vbmRes.error) {
        if (isSchemaMissingError(vbmRes.error)) {
          missingSchema = true;
          setVariableBillMonths([]);
        } else {
          throw vbmRes.error;
        }
      } else {
        setVariableBillMonths(vbmRes.data || []);
      }

      if (transfersRes.error) {
        if (isSchemaMissingError(transfersRes.error)) {
          setBucketTransfers([]);
        } else {
          throw transfersRes.error;
        }
      } else {
        setBucketTransfers(sortBucketTransfersDesc(transfersRes.data || []));
      }

      setSchemaMigrationRequired(missingSchema);
    } catch (err) {
      if (isSchemaMissingError(err)) {
        setSchemaMigrationRequired(true);
        setBudgetSettings(normalizeBudgetSettings(null, user.id));
        setSinkingFunds([]);
        setVariableBillMonths([]);
        setBucketTransfers([]);
      } else {
        setError(err.message);
      }
    } finally {
      setLoading(false);
    }
  }, [user, targetYear, targetMonth1Based]);

  useEffect(() => {
    refreshBudgetPlan();
  }, [refreshBudgetPlan]);

  const saveBudgetSettings = async (updates) => {
    if (!user) return { data: null, error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const rawGrocery =
        updates.grocery_budget !== undefined && updates.grocery_budget !== null && updates.grocery_budget !== ''
          ? Number(updates.grocery_budget)
          : Number(budgetSettings.grocery_budget ?? DEFAULT_BUDGET_SETTINGS.grocery_budget);
      const groceryBudget = Number.isFinite(rawGrocery)
        ? Math.max(0, rawGrocery)
        : DEFAULT_BUDGET_SETTINGS.grocery_budget;

      const rawUtilities =
        updates.utilities_budget !== undefined &&
        updates.utilities_budget !== null &&
        updates.utilities_budget !== ''
          ? Number(updates.utilities_budget)
          : Number(budgetSettings.utilities_budget ?? DEFAULT_BUDGET_SETTINGS.utilities_budget);
      const utilitiesBudget = Number.isFinite(rawUtilities)
        ? Math.max(0, rawUtilities)
        : DEFAULT_BUDGET_SETTINGS.utilities_budget;

      const payload = {
        user_id: user.id,
        emergency_mode: updates.emergency_mode ?? budgetSettings.emergency_mode ?? 'percent',
        emergency_value: Number(updates.emergency_value ?? budgetSettings.emergency_value ?? 20),
        emergency_current_balance: Number(
          updates.emergency_current_balance ?? budgetSettings.emergency_current_balance ?? 0,
        ),
        emergency_target: Number(updates.emergency_target ?? budgetSettings.emergency_target ?? 0),
        default_spillover_wants_pct: Number(
          updates.default_spillover_wants_pct ?? budgetSettings.default_spillover_wants_pct ?? 50,
        ),
        grocery_budget: groceryBudget,
        utilities_budget: utilitiesBudget,
        updated_at: new Date().toISOString(),
      };

      let { data: saved, error: err } = await supabase
        .from('budget_settings')
        .upsert([payload], { onConflict: 'user_id' })
        .select('*')
        .single();

      if (err && isSchemaMissingError(err)) {
        const { utilities_budget: _ub, ...v23Payload } = payload;
        const retryV23 = await supabase
          .from('budget_settings')
          .upsert([v23Payload], { onConflict: 'user_id' })
          .select('*')
          .single();
        if (!retryV23.error) {
          const normalized = normalizeBudgetSettings(
            { ...retryV23.data, utilities_budget: utilitiesBudget },
            user.id,
          );
          setBudgetSettings(normalized);
          return { data: normalized, error: null };
        }

        if (isSchemaMissingError(retryV23.error)) {
          const { grocery_budget: _gb, ...legacyPayload } = v23Payload;
          const retryLegacy = await supabase
            .from('budget_settings')
            .upsert([legacyPayload], { onConflict: 'user_id' })
            .select('*')
            .single();
          if (!retryLegacy.error) {
            const normalized = normalizeBudgetSettings(
              { ...retryLegacy.data, grocery_budget: groceryBudget, utilities_budget: utilitiesBudget },
              user.id,
            );
            setBudgetSettings(normalized);
            return { data: normalized, error: null };
          }
          saved = retryLegacy.data;
          err = retryLegacy.error;
        } else {
          saved = retryV23.data;
          err = retryV23.error;
        }
      }

      if (err) throw err;
      const normalized = normalizeBudgetSettings(saved, user.id);
      setBudgetSettings(normalized);
      setSchemaMigrationRequired(false);
      return { data: normalized, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      if (isSchemaMissingError(err)) setSchemaMigrationRequired(true);
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const addSinkingFund = async (fund) => {
    if (!user) return { data: null, error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const payload = {
        user_id: user.id,
        name: String(fund.name || '').trim(),
        target_amount: Number(fund.target_amount),
        saved_amount: Number(fund.saved_amount ?? 0),
        target_date: fund.target_date,
        cadence: fund.cadence || 'one_time',
        monthly_override:
          fund.monthly_override === '' || fund.monthly_override === undefined
            ? null
            : fund.monthly_override === null
              ? null
              : Number(fund.monthly_override),
        is_active: fund.is_active !== false,
      };

      const { data: created, error: err } = await supabase
        .from('sinking_funds')
        .insert([payload])
        .select('*')
        .single();

      if (err) throw err;
      setSinkingFunds((prev) =>
        [...prev, created].sort((a, b) => String(a.target_date).localeCompare(String(b.target_date))),
      );
      setSchemaMigrationRequired(false);
      return { data: created, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      if (isSchemaMissingError(err)) setSchemaMigrationRequired(true);
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const updateSinkingFund = async (id, updates) => {
    if (!user) return { data: null, error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const payload = { ...updates };
      if (payload.monthly_override === '') payload.monthly_override = null;

      const { data: updated, error: err } = await supabase
        .from('sinking_funds')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select('*')
        .single();

      if (err) throw err;
      setSinkingFunds((prev) => prev.map((f) => (f.id === id ? updated : f)));
      return { data: updated, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      if (isSchemaMissingError(err)) setSchemaMigrationRequired(true);
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteSinkingFund = async (id) => {
    if (!user) return { error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('sinking_funds')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setSinkingFunds((prev) => prev.filter((f) => f.id !== id));
      return { error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      if (isSchemaMissingError(err)) setSchemaMigrationRequired(true);
      setError(msg);
      return { error: msg };
    } finally {
      setLoading(false);
    }
  };

  const setVariableBillSettled = async (
    recurringId,
    isSettled,
    overrideYear = targetYear,
    overrideMonth1Based = targetMonth1Based,
  ) => {
    if (!user) return { data: null, error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const payload = {
        user_id: user.id,
        recurring_id: recurringId,
        year: Number(overrideYear),
        month: Number(overrideMonth1Based),
        is_settled: Boolean(isSettled),
        settled_at: isSettled ? new Date().toISOString() : null,
      };

      const { data: saved, error: err } = await supabase
        .from('variable_bill_months')
        .upsert([payload], { onConflict: 'user_id,recurring_id,year,month' })
        .select('*')
        .single();

      if (err) throw err;
      setVariableBillMonths((prev) => {
        const idx = prev.findIndex(
          (v) =>
            v.recurring_id === recurringId &&
            Number(v.year) === Number(overrideYear) &&
            Number(v.month) === Number(overrideMonth1Based),
        );
        if (idx >= 0) {
          const next = [...prev];
          next[idx] = saved;
          return next;
        }
        return [...prev, saved];
      });
      setSchemaMigrationRequired(false);
      return { data: saved, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? MIGRATION_REQUIRED_ERROR : err.message;
      if (isSchemaMissingError(err)) setSchemaMigrationRequired(true);
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const addBucketTransfer = async (transfer) => {
    if (!user) return { data: null, error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const amountNum = Number(transfer?.amount);
      if (!Number.isFinite(amountNum) || amountNum <= 0) {
        const msg = 'Transfer amount must be greater than zero.';
        setError(msg);
        return { data: null, error: msg };
      }

      const fromBucket = String(transfer?.from_bucket ?? '').trim().toLowerCase();
      const toBucket = String(transfer?.to_bucket ?? '').trim().toLowerCase();
      const fromSinkingFundId =
        fromBucket === 'sinking' ? transfer?.from_sinking_fund_id || null : null;
      const toSinkingFundId = toBucket === 'sinking' ? transfer?.to_sinking_fund_id || null : null;

      const payload = {
        user_id: user.id,
        transfer_date: transfer?.transfer_date || todayLocalYmd(),
        from_bucket: fromBucket,
        from_sinking_fund_id: fromSinkingFundId,
        to_bucket: toBucket,
        to_sinking_fund_id: toSinkingFundId,
        amount: amountNum,
        note: transfer?.note ? String(transfer.note).trim() : null,
      };

      const { data: created, error: err } = await supabase
        .from('bucket_transfers')
        .insert([payload])
        .select('*')
        .single();

      if (err) throw err;
      setBucketTransfers((prev) => sortBucketTransfersDesc([created, ...prev]));
      return { data: created, error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? V2_4_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteBucketTransfer = async (id) => {
    if (!user) return { error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('bucket_transfers')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setBucketTransfers((prev) => prev.filter((t) => t.id !== id));
      return { error: null };
    } catch (err) {
      const msg = isSchemaMissingError(err) ? V2_4_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { error: msg };
    } finally {
      setLoading(false);
    }
  };

  const computePlan = useCallback(
    ({
      monthExpenses = [],
      monthIncome = [],
      allExpenses = null,
      allIncome = null,
      recurring = [],
      bucketTransfers: overrideBucketTransfers = null,
      todayYmd,
      visibleWalletIds = null,
    }) =>
      computeBudgetPlan({
        year: targetYear,
        month: targetMonth1Based,
        monthExpenses,
        monthIncome,
        allExpenses,
        allIncome,
        recurring,
        budgetSettings,
        sinkingFunds,
        variableBillMonths,
        bucketTransfers: overrideBucketTransfers ?? bucketTransfers,
        todayYmd,
        visibleWalletIds,
      }),
    [
      targetYear,
      targetMonth1Based,
      budgetSettings,
      sinkingFunds,
      variableBillMonths,
      bucketTransfers,
    ],
  );

  return {
    budgetSettings,
    sinkingFunds,
    variableBillMonths,
    bucketTransfers,
    schemaMigrationRequired,
    loading,
    error,
    refreshBudgetPlan,
    saveBudgetSettings,
    addSinkingFund,
    updateSinkingFund,
    deleteSinkingFund,
    setVariableBillSettled,
    addBucketTransfer,
    deleteBucketTransfer,
    computePlan,
  };
};
