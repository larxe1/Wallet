import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  computeBudgetPlan,
  DEFAULT_BUDGET_SETTINGS,
  isSchemaMissingError,
  MIGRATION_REQUIRED_ERROR,
  normalizeWantsSweepMode,
  toCents,
  todayLocalYmd,
  V2_4_MIGRATION_REQUIRED_ERROR,
  V2_7_MIGRATION_REQUIRED_ERROR,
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
  merged.auto_sort_categories =
    raw?.auto_sort_categories !== undefined && raw?.auto_sort_categories !== null
      ? Boolean(raw.auto_sort_categories)
      : DEFAULT_BUDGET_SETTINGS.auto_sort_categories;
  merged.wants_sweep_mode = normalizeWantsSweepMode(
    raw?.wants_sweep_mode ?? DEFAULT_BUDGET_SETTINGS.wants_sweep_mode,
  );
  return merged;
}

function isMissingDeleteSinkingFundRpcError(err) {
  if (!err) return false;
  if (isSchemaMissingError(err)) return true;
  const code = String(err.code || '').toUpperCase();
  const msg = String(err.message || err.details || err.hint || err || '');
  return (
    code === 'PGRST202' ||
    code === '42883' ||
    /function.*delete_sinking_fund_clean.*does not exist/i.test(msg)
  );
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

  const refreshBudgetPlan = useCallback(async ({ silent = false } = {}) => {
    if (!user) return;
    if (!silent) setLoading(true);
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
      if (!silent) setLoading(false);
    }
  }, [user]);

  useEffect(() => {
    refreshBudgetPlan();
  }, [refreshBudgetPlan]);

  useEffect(() => {
    if (!user) return undefined;
    const handleRefresh = () => {
      refreshBudgetPlan({ silent: true });
    };
    window.addEventListener('moneytracker:refresh-data', handleRefresh);
    return () => window.removeEventListener('moneytracker:refresh-data', handleRefresh);
  }, [user, refreshBudgetPlan]);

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

      const autoSortCategories =
        updates.auto_sort_categories !== undefined && updates.auto_sort_categories !== null
          ? Boolean(updates.auto_sort_categories)
          : Boolean(
              budgetSettings.auto_sort_categories ?? DEFAULT_BUDGET_SETTINGS.auto_sort_categories,
            );

      const wantsSweepMode = normalizeWantsSweepMode(
        updates.wants_sweep_mode ??
          budgetSettings.wants_sweep_mode ??
          DEFAULT_BUDGET_SETTINGS.wants_sweep_mode,
      );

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
        auto_sort_categories: autoSortCategories,
        wants_sweep_mode: wantsSweepMode,
        updated_at: new Date().toISOString(),
      };

      let { data: saved, error: err } = await supabase
        .from('budget_settings')
        .upsert([payload], { onConflict: 'user_id' })
        .select('*')
        .single();

      if (err && isSchemaMissingError(err)) {
        const { wants_sweep_mode: _wsm, ...v28Payload } = payload;
        const retryV28 = await supabase
          .from('budget_settings')
          .upsert([v28Payload], { onConflict: 'user_id' })
          .select('*')
          .single();
        if (!retryV28.error) {
          const normalized = normalizeBudgetSettings(
            { ...retryV28.data, wants_sweep_mode: wantsSweepMode },
            user.id,
          );
          setBudgetSettings(normalized);
          return { data: normalized, error: null };
        }

        if (isSchemaMissingError(retryV28.error)) {
          const { auto_sort_categories: _asc, ...v27Payload } = v28Payload;
          const retryV27 = await supabase
            .from('budget_settings')
            .upsert([v27Payload], { onConflict: 'user_id' })
            .select('*')
            .single();
          if (!retryV27.error) {
            const normalized = normalizeBudgetSettings(
              {
                ...retryV27.data,
                auto_sort_categories: autoSortCategories,
                wants_sweep_mode: wantsSweepMode,
              },
              user.id,
            );
            setBudgetSettings(normalized);
            return { data: normalized, error: null };
          }

          if (isSchemaMissingError(retryV27.error)) {
            const { utilities_budget: _ub, ...v23Payload } = v27Payload;
            const retryV23 = await supabase
              .from('budget_settings')
              .upsert([v23Payload], { onConflict: 'user_id' })
              .select('*')
              .single();
            if (!retryV23.error) {
              const normalized = normalizeBudgetSettings(
                {
                  ...retryV23.data,
                  utilities_budget: utilitiesBudget,
                  auto_sort_categories: autoSortCategories,
                  wants_sweep_mode: wantsSweepMode,
                },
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
                  {
                    ...retryLegacy.data,
                    grocery_budget: groceryBudget,
                    utilities_budget: utilitiesBudget,
                    auto_sort_categories: autoSortCategories,
                    wants_sweep_mode: wantsSweepMode,
                  },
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
          } else {
            saved = retryV27.data;
            err = retryV27.error;
          }
        } else {
          saved = retryV28.data;
          err = retryV28.error;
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
        start_date: fund.start_date || null,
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

      let { data: created, error: err } = await supabase
        .from('sinking_funds')
        .insert([payload])
        .select('*')
        .single();

      if (err && isSchemaMissingError(err) && 'start_date' in payload) {
        if (payload.start_date) {
          throw new Error(V2_7_MIGRATION_REQUIRED_ERROR);
        }
        const { start_date: _sd, ...legacyPayload } = payload;
        const retry = await supabase
          .from('sinking_funds')
          .insert([legacyPayload])
          .select('*')
          .single();
        created = retry.data;
        err = retry.error;
      }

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
      if ('start_date' in payload) payload.start_date = payload.start_date || null;

      let { data: updated, error: err } = await supabase
        .from('sinking_funds')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select('*')
        .single();

      if (err && isSchemaMissingError(err) && 'start_date' in payload) {
        if (payload.start_date) {
          throw new Error(V2_7_MIGRATION_REQUIRED_ERROR);
        }
        const { start_date: _sd, ...legacyPayload } = payload;
        const retry = await supabase
          .from('sinking_funds')
          .update(legacyPayload)
          .eq('id', id)
          .eq('user_id', user.id)
          .select('*')
          .single();
        updated = retry.data;
        err = retry.error;
      }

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

  const cleanupSinkingFundFallback = async (id) => {
    const [fromTransferRes, toTransferRes] = await Promise.all([
      supabase
        .from('bucket_transfers')
        .delete()
        .eq('user_id', user.id)
        .eq('from_sinking_fund_id', id),
      supabase
        .from('bucket_transfers')
        .delete()
        .eq('user_id', user.id)
        .eq('to_sinking_fund_id', id),
    ]);
    if (fromTransferRes.error && !isSchemaMissingError(fromTransferRes.error)) {
      throw fromTransferRes.error;
    }
    if (toTransferRes.error && !isSchemaMissingError(toTransferRes.error)) {
      throw toTransferRes.error;
    }

    const { error: directIncErr } = await supabase
      .from('income')
      .update({ budget_allocation: 'exclude', sinking_fund_id: null })
      .eq('user_id', user.id)
      .eq('budget_allocation', 'sinking')
      .eq('sinking_fund_id', id);
    if (directIncErr && !isSchemaMissingError(directIncErr)) {
      throw directIncErr;
    }

    const { data: splitRows, error: splitFetchErr } = await supabase
      .from('income')
      .select('id, sinking_fund_id, allocation_splits')
      .eq('user_id', user.id)
      .eq('budget_allocation', 'split');
    if (splitFetchErr) {
      if (!isSchemaMissingError(splitFetchErr)) {
        throw splitFetchErr;
      }
    } else if (Array.isArray(splitRows)) {
      const remainingSplitKeys = ['wants', 'grocery', 'utilities', 'emergency', 'next_month'];
      for (const row of splitRows) {
        const splits =
          row.allocation_splits && typeof row.allocation_splits === 'object'
            ? row.allocation_splits
            : {};
        if (row.sinking_fund_id !== id && splits.sinking_fund_id !== id) {
          continue;
        }
        const { sinking: _omitSinking, sinking_fund_id: _omitFundId, ...cleanedSplits } = splits;
        const remainingCents = remainingSplitKeys.reduce(
          (sum, key) => sum + Math.max(0, toCents(cleanedSplits[key])),
          0,
        );
        const updatePayload =
          remainingCents <= 0
            ? { budget_allocation: 'exclude', allocation_splits: null, sinking_fund_id: null }
            : { allocation_splits: cleanedSplits, sinking_fund_id: null };
        const { error: splitUpdateErr } = await supabase
          .from('income')
          .update(updatePayload)
          .eq('id', row.id)
          .eq('user_id', user.id);
        if (splitUpdateErr) throw splitUpdateErr;
      }
    }

    const { error: clearExpErr } = await supabase
      .from('expenses')
      .update({ sinking_fund_id: null })
      .eq('user_id', user.id)
      .eq('sinking_fund_id', id);
    if (clearExpErr && !isSchemaMissingError(clearExpErr)) {
      throw clearExpErr;
    }

    const { error: deleteFundErr } = await supabase
      .from('sinking_funds')
      .delete()
      .eq('id', id)
      .eq('user_id', user.id);
    if (deleteFundErr) throw deleteFundErr;
  };

  const deleteSinkingFund = async (id) => {
    if (!user) return { error: 'Not signed in' };
    setLoading(true);
    setError(null);
    try {
      const { error: rpcErr } = await supabase.rpc('delete_sinking_fund_clean', {
        p_fund_id: id,
      });

      if (rpcErr) {
        if (isMissingDeleteSinkingFundRpcError(rpcErr)) {
          await cleanupSinkingFundFallback(id);
        } else {
          throw rpcErr;
        }
      }

      setSinkingFunds((prev) => prev.filter((f) => f.id !== id));
      setBucketTransfers((prev) =>
        prev.filter((t) => t.from_sinking_fund_id !== id && t.to_sinking_fund_id !== id),
      );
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
