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
  V2_10_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';
import { fetchAllPages } from '../utils/supabasePagination';

const V2_1_INCOME_ALLOCATIONS = new Set(['exclude', 'budget', 'wants', 'emergency', 'sinking']);
const VALID_DEBT_DIRECTIONS = new Set(['owed_to_me', 'i_owe']);

function normalizeDirection(raw) {
  const norm = String(raw || '').trim().toLowerCase();
  return VALID_DEBT_DIRECTIONS.has(norm) ? norm : 'owed_to_me';
}

function normalizeExpenseClass(raw) {
  return String(raw || '').trim().toLowerCase() === 'essential'
    ? 'essential'
    : 'non_essential';
}

function normalizeDebtRow(row) {
  if (!row) return row;
  return {
    ...row,
    direction: normalizeDirection(row.direction),
    receipt_path: row.receipt_path ?? null,
  };
}

function normalizePaymentRow(row) {
  if (!row) return row;
  return {
    ...row,
    track_as_expense: Boolean(row.track_as_expense),
    expense_id: row.expense_id ?? null,
  };
}

function stripV210DebtFields(payload) {
  const { direction: _dir, receipt_path: _rp, ...rest } = payload;
  return rest;
}

function stripV210PaymentFields(payload) {
  const { track_as_expense: _tae, expense_id: _eid, ...rest } = payload;
  return rest;
}

async function fetchAuthoritativeDebtPayments(userId, debtId) {
  const res = await fetchAllPages(() =>
    supabase
      .from('debt_payments')
      .select('id, amount')
      .eq('user_id', userId)
      .eq('debt_id', debtId)
      .order('id', { ascending: true }),
  );
  if (res.error) {
    throw res.error;
  }
  return res.data || [];
}

async function insertSettlementExpenseRow(userId, payload) {
  const currentPayload = { ...payload, user_id: userId };
  let { data, error } = await supabase
    .from('expenses')
    .insert([currentPayload])
    .select('*')
    .single();

  if (error && isSchemaMissingError(error) && 'receipt_path' in currentPayload && !currentPayload.receipt_path) {
    const { receipt_path: _rp, ...noReceipt } = currentPayload;
    const retry = await supabase.from('expenses').insert([noReceipt]).select('*').single();
    data = retry.data;
    error = retry.error;
  }

  if (error && isSchemaMissingError(error) && 'sinking_fund_id' in currentPayload) {
    const { sinking_fund_id: _sf, ...noSinking } = currentPayload;
    const { receipt_path: _rp, ...cleanNoSinking } = noSinking;
    const retry = await supabase.from('expenses').insert([cleanNoSinking]).select('*').single();
    data = retry.data;
    error = retry.error;
  }

  if (error) {
    return { data: null, error: error.message || 'Failed to record settlement expense.' };
  }
  return { data, error: null };
}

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

      const sortedDebts = sortDebtsList((debtsRes.data || []).map(normalizeDebtRow));
      const grouped = {};
      for (const debt of sortedDebts) {
        grouped[debt.id] = [];
      }
      for (const rawPayment of paymentsRes.data || []) {
        const payment = normalizePaymentRow(rawPayment);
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
    const direction = normalizeDirection(debt?.direction);
    if (!borrowerName) {
      const msg =
        direction === 'i_owe'
          ? 'Person / lender name is required.'
          : 'Borrower name is required.';
      setError(msg);
      return { data: null, error: msg };
    }
    if (!Number.isFinite(parsedAmount) || parsedAmount <= 0) {
      const msg = 'Debt amount must be greater than zero.';
      setError(msg);
      return { data: null, error: msg };
    }

    const receiptPath = debt?.receipt_path ? String(debt.receipt_path).trim() : null;
    const isIOwe = direction === 'i_owe';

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
        direction,
        receipt_path: receiptPath,
        default_track_as_income: isIOwe ? false : Boolean(debt?.default_track_as_income),
        default_income_allocation: normalizeAllocation(debt?.default_income_allocation),
        settled_at: null,
      };

      let { data: created, error: err } = await supabase
        .from('debts')
        .insert([payload])
        .select('*')
        .single();

      if (err && isSchemaMissingError(err)) {
        if (isIOwe || receiptPath) {
          throw new Error(V2_10_MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('debts')
          .insert([stripV210DebtFields(payload)])
          .select('*')
          .single();
        created = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      const normalized = normalizeDebtRow(created);
      setSchemaMissing(false);
      setDebts((prev) => sortDebtsList([normalized, ...prev]));
      setPaymentsByDebt((prev) => ({ ...prev, [normalized.id]: [] }));
      return { data: normalized, error: null };
    } catch (err) {
      if (err?.message === V2_10_MIGRATION_REQUIRED_ERROR) {
        setError(err.message);
        return { data: null, error: err.message };
      }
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

      if (payload.direction !== undefined) {
        payload.direction = normalizeDirection(payload.direction);
      }
      if (payload.receipt_path !== undefined) {
        payload.receipt_path = payload.receipt_path ? String(payload.receipt_path).trim() : null;
      }

      if (payload.borrower_name !== undefined) {
        const trimmed = String(payload.borrower_name || '').trim();
        if (!trimmed) {
          const msg = 'Name is required.';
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

      const hasV210Fields = 'direction' in payload || 'receipt_path' in payload;
      let { data: updated, error: err } = await supabase
        .from('debts')
        .update(payload)
        .eq('id', id)
        .eq('user_id', user.id)
        .select('*')
        .single();

      if (err && isSchemaMissingError(err) && hasV210Fields) {
        if (payload.direction === 'i_owe' || payload.receipt_path) {
          throw new Error(V2_10_MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('debts')
          .update(stripV210DebtFields(payload))
          .eq('id', id)
          .eq('user_id', user.id)
          .select('*')
          .single();
        updated = retry.data;
        err = retry.error;
      }

      if (err) throw err;
      const normalized = normalizeDebtRow(updated);
      setDebts((prev) => sortDebtsList(prev.map((d) => (d.id === id ? normalized : d))));
      return { data: normalized, error: null };
    } catch (err) {
      if (err?.message === V2_10_MIGRATION_REQUIRED_ERROR) {
        setError(err.message);
        return { data: null, error: err.message };
      }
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
      paid_date,
      trackAsIncome,
      track_as_income,
      incomeAllocation,
      income_allocation,
      sinkingFundId,
      sinking_fund_id,
      allocationSplits,
      allocation_splits,
      trackAsExpense,
      track_as_expense,
      expenseId,
      expense_id,
      categoryId,
      category_id,
      paymentMethodId,
      payment_method_id,
      expenseClass,
      expense_class,
      walletId,
      wallet_id,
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

    const isIOwe = normalizeDirection(debt.direction) === 'i_owe';
    const paymentAmount = fromCents(toCents(parsedAmount));
    const rawPaidDate = paidDate ?? paid_date;
    const paidDateYmd = rawPaidDate ? String(rawPaidDate).slice(0, 10) : todayLocalYmd();
    const resolvedWalletId = walletId ?? wallet_id ?? null;
    const resolvedTrackAsIncome = trackAsIncome ?? track_as_income;
    const resolvedTrackAsExpense = trackAsExpense ?? track_as_expense;
    const resolvedExistingExpenseId = expenseId ?? expense_id ?? null;

    const shouldTrackAsIncome = isIOwe
      ? false
      : resolvedTrackAsIncome !== undefined
        ? Boolean(resolvedTrackAsIncome)
        : Boolean(debt.default_track_as_income);
    const shouldTrackAsExpense = isIOwe ? Boolean(resolvedTrackAsExpense) : false;

    const resolvedAlloc = normalizeAllocation(
      incomeAllocation ?? income_allocation ?? debt.default_income_allocation ?? 'exclude',
    );
    const resolvedSinkingId = sinkingFundId ?? sinking_fund_id ?? null;
    const resolvedSplits = allocationSplits ?? allocation_splits ?? {};

    if (shouldTrackAsIncome && !resolvedWalletId) {
      const msg = 'Select a wallet to record this repayment as income.';
      setError(msg);
      return { data: null, error: msg };
    }
    if (shouldTrackAsExpense && !resolvedExistingExpenseId && !resolvedWalletId) {
      const msg = 'Select a wallet to record this payment as an expense.';
      setError(msg);
      return { data: null, error: msg };
    }

    setLoading(true);
    setError(null);
    let createdIncome = null;
    let createdExpense = null;

    try {
      if (shouldTrackAsIncome) {
        const incomePayload = {
          amount: paymentAmount,
          description: `Debt repaid: ${debt.borrower_name}`,
          wallet_id: resolvedWalletId,
          income_date: paidDateYmd,
          budget_allocation: resolvedAlloc,
          sinking_fund_id: resolvedAlloc === 'sinking' ? resolvedSinkingId : null,
          allocation_splits:
            resolvedAlloc === 'split'
              ? buildAllocationSplitsPayload(resolvedSplits, paymentAmount)
              : null,
        };

        const incRes = await insertRepaymentIncomeRow(user.id, incomePayload);
        if (incRes.error) {
          setError(incRes.error);
          return { data: null, error: incRes.error };
        }
        createdIncome = incRes.data;
      }

      if (shouldTrackAsExpense && !resolvedExistingExpenseId) {
        const trimmedNote = note ? String(note).trim() : '';
        const expensePayload = {
          amount: paymentAmount,
          description: trimmedNote
            ? `Debt paid: ${debt.borrower_name} — ${trimmedNote}`
            : `Debt paid: ${debt.borrower_name}`,
          wallet_id: resolvedWalletId,
          expense_date: paidDateYmd,
          category_id: categoryId ?? category_id ?? null,
          payment_method_id: paymentMethodId ?? payment_method_id ?? null,
          expense_class: normalizeExpenseClass(expenseClass ?? expense_class),
          use_emergency_fund: false,
          sinking_fund_id: null,
          variable_bill_id: null,
          is_recurring: false,
        };

        const expRes = await insertSettlementExpenseRow(user.id, expensePayload);
        if (expRes.error) {
          setError(expRes.error);
          return { data: null, error: expRes.error };
        }
        createdExpense = expRes.data;
      }

      const finalExpenseId = resolvedExistingExpenseId || createdExpense?.id || null;
      const paymentPayload = {
        user_id: user.id,
        debt_id: debt.id,
        amount: paymentAmount,
        paid_date: paidDateYmd,
        track_as_income: shouldTrackAsIncome,
        income_allocation: shouldTrackAsIncome ? resolvedAlloc : null,
        income_id: createdIncome?.id || null,
        track_as_expense: shouldTrackAsExpense,
        expense_id: finalExpenseId,
        note: note ? String(note).trim() : null,
      };

      let { data: createdPayment, error: paymentErr } = await supabase
        .from('debt_payments')
        .insert([paymentPayload])
        .select('*')
        .single();

      if (paymentErr && isSchemaMissingError(paymentErr)) {
        if (shouldTrackAsExpense || finalExpenseId) {
          if (createdExpense?.id) {
            await supabase
              .from('expenses')
              .delete()
              .eq('id', createdExpense.id)
              .eq('user_id', user.id);
          }
          if (createdIncome?.id) {
            await supabase
              .from('income')
              .delete()
              .eq('id', createdIncome.id)
              .eq('user_id', user.id);
          }
          throw new Error(V2_10_MIGRATION_REQUIRED_ERROR);
        }
        const retry = await supabase
          .from('debt_payments')
          .insert([stripV210PaymentFields(paymentPayload)])
          .select('*')
          .single();
        createdPayment = retry.data;
        paymentErr = retry.error;
      }

      if (paymentErr) {
        if (createdIncome?.id) {
          await supabase
            .from('income')
            .delete()
            .eq('id', createdIncome.id)
            .eq('user_id', user.id);
        }
        if (createdExpense?.id) {
          await supabase
            .from('expenses')
            .delete()
            .eq('id', createdExpense.id)
            .eq('user_id', user.id);
        }
        throw paymentErr;
      }

      const authoritativePayments = await fetchAuthoritativeDebtPayments(user.id, debt.id);
      const nextPaidCents = authoritativePayments.reduce((s, p) => s + toCents(p.amount), 0);
      const nextPaidAmount = fromCents(nextPaidCents);
      const nextStatus = computeDebtStatus(debt.amount, nextPaidAmount);
      const settledAt =
        nextStatus === 'paid' ? debt.settled_at || new Date().toISOString() : null;

      const { data: updatedDebtRaw, error: debtUpdateErr } = await supabase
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

      const normalizedPayment = normalizePaymentRow(createdPayment);
      const updatedDebt = normalizeDebtRow(updatedDebtRaw);

      setSchemaMissing(false);
      setPaymentsByDebt((prev) => ({
        ...prev,
        [debt.id]: sortPaymentsDesc([normalizedPayment, ...(prev[debt.id] || [])]),
      }));
      setDebts((prev) => sortDebtsList(prev.map((d) => (d.id === debt.id ? updatedDebt : d))));

      return {
        data: {
          payment: normalizedPayment,
          debt: updatedDebt,
          income: createdIncome,
          expense: createdExpense,
        },
        error: null,
      };
    } catch (err) {
      if (err?.message === V2_10_MIGRATION_REQUIRED_ERROR) {
        setError(err.message);
        return { data: null, error: err.message };
      }
      const isMissing = isSchemaMissingError(err);
      if (isMissing) setSchemaMissing(true);
      const msg = isMissing ? V2_8_MIGRATION_REQUIRED_ERROR : err.message;
      setError(msg);
      return { data: null, error: msg };
    } finally {
      setLoading(false);
    }
  };

  const deleteDebtPayment = async (
    paymentOrId,
    { deleteLinkedIncome = false, deleteLinkedExpense = false } = {},
  ) => {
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

      const debtId = paymentObj.debt_id;
      const parentDebt = debts.find((d) => d.id === debtId) || null;
      const authoritativePayments = await fetchAuthoritativeDebtPayments(user.id, debtId);

      let updatedDebt = parentDebt;
      if (parentDebt) {
        const nextPaidCents = authoritativePayments.reduce((s, p) => s + toCents(p.amount), 0);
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
        updatedDebt = normalizeDebtRow(savedDebt);
      }

      const remainingPayments = (paymentsByDebt[debtId] || []).filter(
        (p) => p.id !== paymentObj.id,
      );

      setPaymentsByDebt((prev) => ({
        ...prev,
        [debtId]: remainingPayments,
      }));
      if (updatedDebt) {
        setDebts((prev) => sortDebtsList(prev.map((d) => (d.id === debtId ? updatedDebt : d))));
      }

      let linkedCleanupError = null;
      if (deleteLinkedIncome && paymentObj.income_id) {
        const { error: incDelErr } = await supabase
          .from('income')
          .delete()
          .eq('id', paymentObj.income_id)
          .eq('user_id', user.id);
        if (incDelErr) {
          linkedCleanupError = incDelErr.message || 'Failed to delete linked income.';
        }
      }

      if (deleteLinkedExpense && paymentObj.expense_id) {
        const { error: expDelErr } = await supabase
          .from('expenses')
          .delete()
          .eq('id', paymentObj.expense_id)
          .eq('user_id', user.id);
        if (expDelErr) {
          linkedCleanupError = linkedCleanupError
            ? `${linkedCleanupError} ${expDelErr.message || 'Failed to delete linked expense.'}`
            : expDelErr.message || 'Failed to delete linked expense.';
        }
      }

      if (linkedCleanupError) {
        setError(linkedCleanupError);
        return {
          data: { deletedPaymentId: paymentObj.id, debt: updatedDebt },
          error: linkedCleanupError,
        };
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
        const direction = normalizeDirection(debt?.direction);
        const receiptPath = debt?.receipt_path ? String(debt.receipt_path).trim() : null;
        const isIOwe = direction === 'i_owe';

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
          direction,
          receipt_path: receiptPath,
          default_track_as_income: isIOwe ? false : Boolean(debt?.default_track_as_income),
          default_income_allocation: normalizeAllocation(debt?.default_income_allocation),
          settled_at: null,
        };

        try {
          let { data: createdRow, error: err } = await supabase
            .from('debts')
            .insert([payload])
            .select('*')
            .single();

          if (err && isSchemaMissingError(err)) {
            if (isIOwe || receiptPath) {
              throw new Error(V2_10_MIGRATION_REQUIRED_ERROR);
            }
            const retry = await supabase
              .from('debts')
              .insert([stripV210DebtFields(payload)])
              .select('*')
              .single();
            createdRow = retry.data;
            err = retry.error;
          }

          if (err) throw err;
          created.push(normalizeDebtRow(createdRow));
        } catch (err) {
          if (err?.message === V2_10_MIGRATION_REQUIRED_ERROR) {
            failed.push({ borrower_name: borrowerName, error: err.message });
            continue;
          }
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
    createDebt: addDebt,
    createDebtsBatch,
    updateDebt,
    deleteDebt,
    recordDebtPayment,
    deleteDebtPayment,
  };
};
