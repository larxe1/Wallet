import { useState, useEffect, useCallback } from 'react';
import { supabase } from '../lib/supabase';
import { useAuth } from '../context/AuthContext';
import {
  buildAllocationSplitsPayload,
  fromCents,
  INCOME_ALLOCATIONS,
  isIncomeAllocationConstraintError,
  isSchemaMissingError,
  toCents,
  todayLocalYmd,
  V2_3_MIGRATION_REQUIRED_ERROR,
  V2_4_MIGRATION_REQUIRED_ERROR,
  V2_8_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';
import { fetchAllPages } from '../utils/supabasePagination';

const V2_1_INCOME_ALLOCATIONS = new Set(['exclude', 'budget', 'wants', 'emergency', 'sinking']);

function computeDebtStatus(amount, paidAmount) {
  const totalNum = Math.max(0, fromCents(toCents(amount)));
  const paidNum = Math.max(0, fromCents(toCents(paidAmount)));
  if (totalNum > 0 && paidNum >= totalNum - 0.005) return 'paid';
  if (paidNum > 0) return 'partial';
  return 'open';
}

function normalizeAllocation(rawAlloc) {
  const norm = String(rawAlloc || '').trim().toLowerCase();
  return INCOME_ALLOCATIONS.includes(norm) ? norm : 'exclude';
}

function sortDebtsList(list) {
  const statusRank = { open: 0, partial: 1, paid: 2 };
  return [...(list || [])].sort((a, b) => {
    const ra = statusRank[a?.status] ?? 3;
    const rb = statusRank[b?.status] ?? 3;
    if (ra !== rb) return ra - rb;
    const da = a?.due_date ? String(a.due_date) : '9999-12-31';
    const db = b?.due_date ? String(b.due_date) : '9999-12-31';
    if (da !== db) return da.localeCompare(db);
    return String(b?.created_at || '').localeCompare(String(a?.created_at || ''));
  });
}

function sortPaymentsDesc(list) {
  return [...(list || [])].sort((a, b) => {
    const da = String(a?.paid_date || '');
    const db = String(b?.paid_date || '');
    if (db !== da) return db.localeCompare(da);
    return String(b?.created_at || '').localeCompare(String(a?.created_at || ''));
  });
}

async function insertRepaymentIncomeRow(userId, payload) {
  let currentPayload = { ...payload, user_id: userId };
  let { data, error } = await supabase
    .from('income')
    .insert([currentPayload])
    .select('*')
    .single();

  if (
    error &&
    isSchemaMissingError(error) &&
    V2_1_INCOME_ALLOCATIONS.has(currentPayload.budget_allocation) &&
    !currentPayload.allocation_splits
  ) {
    const { allocation_splits: _omitSplits, ...v21Payload } = currentPayload;
    const retryV21 = await supabase
      .from('income')
      .insert([v21Payload])
      .select('*')
      .single();
    data = retryV21.data;
    error = retryV21.error;

    if (
      error &&
      isSchemaMissingError(error) &&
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
        .select('*')
        .single();
      data = retryLegacy.data;
      error = retryLegacy.error;
    }
  }

  if (error) {
    if (isIncomeAllocationConstraintError(error)) {
      const msg =
        currentPayload.budget_allocation === 'utilities'
          ? V2_4_MIGRATION_REQUIRED_ERROR
          : V2_3_MIGRATION_REQUIRED_ERROR;
      return { data: null, error: msg };
    }
    if (isSchemaMissingError(error)) {
      return { data: null, error: V2_3_MIGRATION_REQUIRED_ERROR };
    }
    return { data: null, error: error.message };
  }

  return { data, error: null };
}

export const useDebts = () => {
  const { user } = useAuth();
  const [debts, setDebts] = useState([]);
  const [paymentsByDebt, setPaymentsByDebt] = useState({});
  const [loading, setLoading] = useState(false);
  const [schemaMissing, setSchemaMissing] = useState(false);
  const [error, setError] = useState(null);

  const fetchDebts = useCallback(async ({ silent = false } = {}) => {
    if (!user) return { data: [], error: null };
    if (!silent) setLoading(true);
    setError(null);
    try {
      const [debtsRes, paymentsRes] = await Promise.all([
        fetchAllPages(() =>
          supabase
            .from('debts')
            .select('*')
            .eq('user_id', user.id)
            .order('created_at', { ascending: false })
            .order('id', { ascending: true }),
        ),
        fetchAllPages(() =>
          supabase
            .from('debt_payments')
            .select('*')
            .eq('user_id', user.id)
            .order('paid_date', { ascending: false })
            .order('created_at', { ascending: false })
            .order('id', { ascending: true }),
        ),
      ]);

      if (debtsRes.error) {
        if (isSchemaMissingError(debtsRes.error)) {
          setSchemaMissing(true);
          setDebts([]);
          setPaymentsByDebt({});
          return { data: [], error: null };
        }
        throw debtsRes.error;
      }

      if (paymentsRes.error) {
        if (isSchemaMissingError(paymentsRes.error)) {
          setSchemaMissing(true);
          setDebts([]);
          setPaymentsByDebt({});
          return { data: [], error: null };
        }
        throw paymentsRes.error;
      }

      const sortedDebts = sortDebtsList(debtsRes.data || []);
      const grouped = {};
      for (const debt of sortedDebts) {
        grouped[debt.id] = [];
      }
      for (const payment of paymentsRes.data || []) {
        if (!payment?.debt_id) continue;
        if (!grouped[payment.debt_id]) {
          grouped[payment.debt_id] = [];
        }
        grouped[payment.debt_id].push(payment);
      }
      for (const debtId of Object.keys(grouped)) {
        grouped[debtId] = sortPaymentsDesc(grouped[debtId]);
      }

      setSchemaMissing(false);
      setDebts(sortedDebts);
      setPaymentsByDebt(grouped);
      return { data: sortedDebts, error: null };
    } catch (err) {
      if (isSchemaMissingError(err)) {
        setSchemaMissing(true);
        setDebts([]);
        setPaymentsByDebt({});
        return { data: [], error: null };
      }
      const msg = err.message || 'Failed to load debts.';
      setError(msg);
      return { data: null, error: msg };
    } finally {
      if (!silent) setLoading(false);
    }
  }, [user]);

  useEffect(() => {
    fetchDebts();
  }, [fetchDebts]);

  useEffect(() => {
    if (!user) return undefined;
    const handleRefresh = () => {
      fetchDebts({ silent: true });
    };
    window.addEventListener('moneytracker:refresh-data', handleRefresh);
    return () => window.removeEventListener('moneytracker:refresh-data', handleRefresh);
  }, [user, fetchDebts]);

  const addDebt = async (debt) => {
    if (!user) return { data: null, error: 'Not signed in' };
    const borrowerName = String(debt?.borrower_name || '').trim();
    const parsedAmount = Number(debt?.amount);
    if (!borrowerName) {
      const msg = 'Borrower name is required.';
      setError(msg);
      return { data: null, error: msg };
    }
    if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
      const msg = 'Debt amount must be greater than zero.';
      setError(msg);
      return { data: null, error: msg };
    }

    setLoading(true);
    setError(null);
    try {
      const payload = {
        user_id: user.id,
        borrower_name: borrowerName,
        amount: fromCents(toCents(parsedAmount)),
        paid_amount: 0,
        description: debt?.description ? String(debt.description).trim() : null,
        lent_date: debt?.lent_date ? String(debt.lent_date).slice(0, 10) : todayLocalYmd(),
        due_date: debt?.due_date ? String(debt.due_date).slice(0, 10) : null,
        status: 'open',
        default_track_as_income: Boolean(debt?.default_track_as_income),
        default_income_allocation: normalizeAllocation(debt?.default_income_allocation),
        settled_at: null,
      };

      const { data: created, error: err } = await supabase
        .from('debts')
        .insert([payload])
        .select('*')
        .single();

      if (err) throw err;
      setSchemaMissing(false);
      setDebts((prev) => sortDebtsList([created, ...prev]));
      setPaymentsByDebt((prev) => ({ ...prev, [created.id]: [] }));
      return { data: created, error: null };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setSchemaMissing(true);
      const msg = isMissing ? V2_8_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const updateDebt = async (id, updates) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!id) return { data: null, error: 'Debt ID is required.' };
    setLoading(true);
    setError(null);
    try {
      const existing = debts.find((d) => d.id === id) || null;
      const payload = { ...updates, updated_at: new Date().toISOString() };

      if (payload.borrower_name !== undefined) {
        const trimmed = String(payload.borrower_name || '').trim();
        if (!trimmed) {
          const msg = 'Borrower name is required.';
          setError(msg);
          return { data: null, error: msg };
        }
        payload.borrower_name = trimmed;
      }

      if (payload.amount !== undefined) {
        const parsedAmount = Number(payload.amount);
        if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
          const msg = 'Debt amount must be greater than zero.';
          setError(msg);
          return { data: null, error: msg };
        }
        payload.amount = fromCents(toCents(parsedAmount));
      }

      if (payload.description !== undefined) {
        payload.description = payload.description ? String(payload.description).trim() : null;
      }
      if (payload.due_date !== undefined) {
        payload.due_date = payload.due_date ? String(payload.due_date).slice(0, 10) : null;
      }
      if (payload.lent_date !== undefined && payload.lent_date) {
        payload.lent_date = String(payload.lent_date).slice(0, 10);
      }
      if (payload.default_track_as_income !== undefined) {
        payload.default_track_as_income = Boolean(payload.default_track_as_income);
      }
      if (payload.default_income_allocation !== undefined) {
        payload.default_income_allocation = normalizeAllocation(payload.default_income_allocation);
      }

      if (existing && (payload.amount !== undefined || payload.paid_amount !== undefined)) {
        const nextAmount = payload.amount !== undefined ? payload.amount : existing.amount;
        const nextPaid = payload.paid_amount !== undefined ? payload.paid_amount : existing.paid_amount;
        const nextStatus = computeDebtStatus(nextAmount, nextPaid);
        payload.status = nextStatus;
        payload.settled_at =
          nextStatus === 'paid' ? existing.settled_at || new Date().toISOString() : null;
      }

      const { data: updated, error: err } = await supabase
        .from('debts')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select('*')
        .single();

      if (err) throw err;
      setDebts((prev) => sortDebtsList(prev.map((d) => (d.id === id ? updated : d))));
      return { data: updated, error: null };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setSchemaMissing(true);
      const msg = isMissing ? V2_8_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteDebt = async (id) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!id) return { data: null, error: 'Debt ID is required.' };
    setLoading(true);
    setError(null);
    try {
      const { error: err } = await supabase
        .from('debts')
        .delete()
        .eq('id', id)
        .eq('user_id', user.id);

      if (err) throw err;
      setDebts((prev) => prev.filter((d) => d.id !== id));
      setPaymentsByDebt((prev) => {
        const next = { ...prev };
        delete next[id];
        return next;
      });
      return { data: { id }, error: null };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setSchemaMissing(true);
      const msg = isMissing ? V2_8_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const recordDebtPayment = async (
    debt,
    {
      amount,
      paidDate,
      trackAsIncome,
      incomeAllocation,
      sinkingFundId,
      allocationSplits,
      walletId,
      note,
    } = {},
  ) => {
    if (!user) return { data: null, error: 'Not signed in' };
    if (!debt || !debt.id) return { data: null, error: 'Debt record is required.' };

    const parsedAmount = Number(amount);
    if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
      const msg = 'Payment amount must be greater than zero.';
      setError(msg);
      return { data: null, error: msg };
    }

    const paymentAmount = fromCents(toCents(parsedAmount));
    const paidDateYmd = paidDate ? String(paidDate).slice(0, 10) : todayLocalYmd();
    const shouldTrackAsIncome =
      trackAsIncome !== undefined ? Boolean(trackAsIncome) : Boolean(debt.default_track_as_income);
    const resolvedAlloc = normalizeAllocation(
      incomeAllocation ?? debt.default_income_allocation ?? 'exclude',
    );

    if (shouldTrackAsIncome && !walletId) {
      const msg = 'Select a wallet to record this repayment as income.';
      setError(msg);
      return { data: null, error: msg };
    }

    setLoading(true);
    setError(null);
    let createdIncome = null;

    try {
      if (shouldTrackAsIncome) {
        const incomePayload = {
          amount: paymentAmount,
          description: `Debt repaid: ${debt.borrower_name}`,
          wallet_id: walletId,
          income_date: paidDateYmd,
          budget_allocation: resolvedAlloc,
          sinking_fund_id: resolvedAlloc === 'sinking' ? sinkingFundId || null : null,
          allocation_splits:
            resolvedAlloc === 'split'
              ? buildAllocationSplitsPayload(allocationSplits || {}, paymentAmount)
              : null,
        };

        const incRes = await insertRepaymentIncomeRow(user.id, incomePayload);
        if (incRes.error) {
          setError(incRes.error);
          return { data: null, error: incRes.error };
        }
        createdIncome = incRes.data;
      }

      const paymentPayload = {
        user_id: user.id,
        debt_id: debt.id,
        amount: paymentAmount,
        paid_date: paidDateYmd,
        track_as_income: shouldTrackAsIncome,
        income_allocation: shouldTrackAsIncome ? resolvedAlloc : null,
        income_id: createdIncome?.id || null,
        note: note ? String(note).trim() : null,
      };

      const { data: createdPayment, error: paymentErr } = await supabase
        .from('debt_payments')
        .insert([paymentPayload])
        .select('*')
        .single();

      if (paymentErr) {
        if (createdIncome?.id) {
          await supabase
            .from('income')
            .delete()
            .eq('id', createdIncome.id)
            .eq('user_id', user.id);
        }
        throw paymentErr;
      }

      const existingPayments = paymentsByDebt[debt.id] || [];
      const nextPaidCents =
        existingPayments.length > 0
          ? existingPayments.reduce((s, p) => s + toCents(p.amount), 0) +
            toCents(createdPayment.amount)
          : toCents(debt.paid_amount) + toCents(createdPayment.amount);
      const nextPaidAmount = fromCents(nextPaidCents);
      const nextStatus = computeDebtStatus(debt.amount, nextPaidAmount);
      const settledAt =
        nextStatus === 'paid' ? debt.settled_at || new Date().toISOString() : null;

      const { data: updatedDebt, error: debtUpdateErr } = await supabase
        .from('debts')
        .update({
          paid_amount: nextPaidAmount,
          status: nextStatus,
          settled_at: settledAt,
          updated_at: new Date().toISOString(),
        })
        .eq('id', debt.id)
        .eq('user_id', user.id)
        .select('*')
        .single();

      if (debtUpdateErr) throw debtUpdateErr;

      setSchemaMissing(false);
      setPaymentsByDebt((prev) => ({
        ...prev,
        [debt.id]: sortPaymentsDesc([createdPayment, ...(prev[debt.id] || [])]),
      }));
      setDebts((prev) => sortDebtsList(prev.map((d) => (d.id === debt.id ? updatedDebt : d))));

      return {
        data: {
          payment: createdPayment,
          debt: updatedDebt,
          income: createdIncome,
        },
        error: null,
      };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setSchemaMissing(true);
      const msg = isMissing ? V2_8_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteDebtPayment = async (paymentOrId, { deleteLinkedIncome = false } = {}) => {
    if (!user) return { data: null, error: 'Not signed in' };

    let paymentObj =
      paymentOrId && typeof paymentOrId === 'object' ? paymentOrId : null;
    if (!paymentObj && paymentOrId) {
      for (const list of Object.values(paymentsByDebt)) {
        const found = (list || []).find((p) => p.id === paymentOrId);
        if (found) {
          paymentObj = found;
          break;
        }
      }
    }

    if (!paymentObj?.id || !paymentObj?.debt_id) {
      return { data: null, error: 'Debt payment not found.' };
    }

    setLoading(true);
    setError(null);
    try {
      const { error: delErr } = await supabase
        .from('debt_payments')
        .delete()
        .eq('id', paymentObj.id)
        .eq('user_id', user.id);

      if (delErr) throw delErr;

      if (deleteLinkedIncome && paymentObj.income_id) {
        await supabase
          .from('income')
          .delete()
          .eq('id', paymentObj.income_id)
          .eq('user_id', user.id);
      }

      const debtId = paymentObj.debt_id;
      const parentDebt = debts.find((d) => d.id === debtId) || null;
      const remainingPayments = (paymentsByDebt[debtId] || []).filter(
        (p) => p.id !== paymentObj.id,
      );

      let updatedDebt = parentDebt;
      if (parentDebt) {
        const nextPaidCents = remainingPayments.reduce((s, p) => s + toCents(p.amount), 0);
        const nextPaidAmount = fromCents(nextPaidCents);
        const nextStatus = computeDebtStatus(parentDebt.amount, nextPaidAmount);
        const settledAt =
          nextStatus === 'paid' ? parentDebt.settled_at || new Date().toISOString() : null;

        const { data: savedDebt, error: updateErr } = await supabase
          .from('debts')
          .update({
            paid_amount: nextPaidAmount,
            status: nextStatus,
            settled_at: settledAt,
            updated_at: new Date().toISOString(),
          })
          .eq('id', debtId)
          .eq('user_id', user.id)
          .select('*')
          .single();

        if (updateErr) throw updateErr;
        updatedDebt = savedDebt;
      }

      setPaymentsByDebt((prev) => ({
        ...prev,
        [debtId]: remainingPayments,
      }));
      if (updatedDebt) {
        setDebts((prev) => sortDebtsList(prev.map((d) => (d.id === debtId ? updatedDebt : d))));
      }

      return {
        data: { deletedPaymentId: paymentObj.id, debt: updatedDebt },
        error: null,
      };
    } catch (err) {
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setSchemaMissing(true);
      const msg = isMissing ? V2_8_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const createDebtsBatch = async (debtPayloads) => {
    if (!user) return { created: [], failed: [], error: 'Not signed in' };
    if (!Array.isArray(debtPayloads) || debtPayloads.length === 0) {
      return { created: [], failed: [], error: null };
    }

    setLoading(true);
    setError(null);
    const created = [];
    const failed = [];

    try {
      for (const debt of debtPayloads) {
        const borrowerName = String(debt?.borrower_name || '').trim();
        const parsedAmount = Number(debt?.amount);
        if (!borrowerName) {
          failed.push({ borrower_name: 'Unnamed', error: 'Borrower name is required.' });
          continue;
        }
        if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
          failed.push({
            borrower_name: borrowerName,
            error: 'Debt amount must be greater than zero.',
          });
          continue;
        }

        const payload = {
          user_id: user.id,
          borrower_name: borrowerName,
          amount: fromCents(toCents(parsedAmount)),
          paid_amount: 0,
          description: debt?.description ? String(debt.description).trim() : null,
          lent_date: debt?.lent_date ? String(debt.lent_date).slice(0, 10) : todayLocalYmd(),
          due_date: debt?.due_date ? String(debt.due_date).slice(0, 10) : null,
          status: 'open',
          default_track_as_income: Boolean(debt?.default_track_as_income),
          default_income_allocation: normalizeAllocation(debt?.default_income_allocation),
          settled_at: null,
        };

        try {
          const { data: createdRow, error: err } = await supabase
            .from('debts')
            .insert([payload])
            .select('*')
            .single();
          if (err) throw err;
          created.push(createdRow);
        } catch (err) {
          const isMissing = isSchemaMissingError(err);
          if (isMissing) setSchemaMissing(true);
          failed.push({
            borrower_name: borrowerName,
            error: isMissing ? V2_8_MIGRATION_REQUIRED_ERROR : err.message || 'Failed to save debt.',
          });
        }
      }

      if (created.length > 0) {
        setSchemaMissing(false);
        await fetchDebts({ silent: true });
      }

      const batchError =
        failed.length > 0
          ? `Failed to create ${failed.length} split debt(s): ${failed
              .map((f) => `${f.borrower_name} (${f.error})`)
              .join(', ')}`
          : null;
      setError(batchError);
      return { created, failed, error: batchError };
    } finally {
      setLoading(false);
    }
  };

  return {
    debts,
    paymentsByDebt,
    loading,
    schemaMissing,
    error,
    fetchDebts,
    addDebt,
    createDebtsBatch,
    updateDebt,
    deleteDebt,
    recordDebtPayment,
    deleteDebtPayment,
  };
};
